package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.*
import com.example.receiver.ActiveAlarmData
import com.example.receiver.ActiveAlarmState
import com.example.ui.theme.*
import com.example.viewmodel.MedicineViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.rotate
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Setup wake flags to show on top of keyguard / lockcreen / draw over apps
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        // Handle alarm trigger actions of launching the app when closed
        intent?.let { handleAlarmIntent(it) }

        val sharedPrefs = getSharedPreferences("theme_prefs", MODE_PRIVATE)
        setContent {
            var isDarkMode by remember {
                mutableStateOf(sharedPrefs.getBoolean("is_dark_mode", true))
            }
            MyApplicationTheme(darkTheme = isDarkMode) {
                MainAppScreen(
                    isDarkMode = isDarkMode,
                    onToggleTheme = {
                        isDarkMode = !isDarkMode
                        sharedPrefs.edit().putBoolean("is_dark_mode", isDarkMode).apply()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAlarmIntent(intent)
    }

    private fun handleAlarmIntent(intent: Intent) {
        val action = intent.getStringExtra("action")
        if (action == "ALARM_TRIGGER") {
            val rId = intent.getIntExtra("reminderId", 0)
            val name = intent.getStringExtra("medicineName") ?: ""
            val details = intent.getStringExtra("medicineDetails") ?: ""
            val time = intent.getStringExtra("timeString") ?: ""
            val date = intent.getStringExtra("dateString") ?: ""

            if (name.isNotEmpty()) {
                ActiveAlarmState.activeAlarm.value = ActiveAlarmData(
                    reminderId = rId,
                    medicineName = name,
                    medicineDetails = details,
                    timeString = time,
                    dateString = date
                )
                Log.d("MainActivity", "Successfully caught exact alarm intent: $name")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainAppScreen(
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: MedicineViewModel = viewModel(
        factory = MedicineViewModel.provideFactory(context.applicationContext as android.app.Application)
    )

    // Collect Room database States
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val activeAlarm by viewModel.activeAlarm.collectAsStateWithLifecycle()

    // App state flows
    var showLoadingScreen by remember { mutableStateOf(true) }
    var currentTab by remember { mutableStateOf("reminders") } // "reminders", "history" or "developer"
    var showAddDialog by remember { mutableStateOf(false) }
    var reminderToEdit by remember { mutableStateOf<MedicineReminder?>(null) }
    var reminderToDelete by remember { mutableStateOf<MedicineReminder?>(null) }
    var historyIdToDelete by remember { mutableStateOf<Int?>(null) }

    // Run-time Notification permission check (Android 13+)
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasNotificationPermission = isGranted
    }

    // Trigger loading screen auto-delay
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        delay(2200) // 2.2 seconds beautiful loading screen
        showLoadingScreen = false
    }

    val animatedBgColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.background,
        animationSpec = tween(durationMillis = 600, easing = EaseInOutCubic),
        label = "bg_color_fade"
    )

    Scaffold(
        modifier = Modifier.fillMaxSize().background(animatedBgColor),
        containerColor = Color.Transparent,
        bottomBar = {
            if (!showLoadingScreen && activeAlarm == null) {
                BottomNavigationBar(
                    currentTab = currentTab,
                    onTabSelected = { currentTab = it }
                )
            }
        },
        floatingActionButton = {
            if (!showLoadingScreen && activeAlarm == null && currentTab == "reminders") {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = Color.White,
                    modifier = Modifier
                        .testTag("add_reminder_fab")
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Reminder",
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                showLoadingScreen -> {
                    LoadingSplashScreen()
                }
                activeAlarm != null -> {
                    AlarmOverlayScreen(
                        alarmData = activeAlarm!!,
                        onTake = {
                            viewModel.recordHistory(
                                reminderId = activeAlarm!!.reminderId,
                                medicineName = activeAlarm!!.medicineName,
                                scheduledTimeString = activeAlarm!!.timeString,
                                dateString = activeAlarm!!.dateString,
                                status = "TAKEN"
                            )
                            viewModel.dismissAlarm()
                        },
                        onSkip = {
                            viewModel.recordHistory(
                                reminderId = activeAlarm!!.reminderId,
                                medicineName = activeAlarm!!.medicineName,
                                scheduledTimeString = activeAlarm!!.timeString,
                                dateString = activeAlarm!!.dateString,
                                status = "MISSED"
                            )
                            viewModel.dismissAlarm()
                        }
                    )
                }
                else -> {
                    // MAIN CONTENT
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        HeaderSection(
                            reminders = reminders,
                            history = history,
                            viewModel = viewModel,
                            isDarkMode = isDarkMode,
                            onToggleTheme = onToggleTheme
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = {
                                fadeIn(animationSpec = tween(250)) togetherWith fadeOut(animationSpec = tween(200))
                            }
                        ) { tab ->
                            when (tab) {
                                "reminders" -> RemindersListTab(
                                    reminders = reminders,
                                    onToggle = { viewModel.toggleReminder(it) },
                                    onEdit = { reminderToEdit = it },
                                    onDelete = { reminderToDelete = it }
                                )
                                "history" -> HistoryListTab(
                                    history = history,
                                    onDeleteHistory = { historyIdToDelete = it }
                                )
                                "developer" -> DeveloperTab()
                            }
                        }
                    }
                }
            }

            // ADD DIALOG
            if (showAddDialog) {
                AddReminderDialog(
                    onDismiss = { showAddDialog = false },
                    onConfirm = { name, details, time, dates, minutesBefore ->
                        viewModel.addReminder(name, details, time, dates, minutesBefore)
                        showAddDialog = false
                    }
                )
            }

            // EDIT DIALOG
            if (reminderToEdit != null) {
                AddReminderDialog(
                    existingReminder = reminderToEdit,
                    onDismiss = { reminderToEdit = null },
                    onConfirm = { name, details, time, dates, minutesBefore ->
                        reminderToEdit?.let {
                            viewModel.updateReminder(it.id, name, details, time, dates, it.isEnabled, minutesBefore)
                        }
                        reminderToEdit = null
                    }
                )
            }

            // REMINDER DELETION CONFIRMATION DIALOG
            if (reminderToDelete != null) {
                AlertDialog(
                    onDismissRequest = { reminderToDelete = null },
                    icon = { Icon(Icons.Default.Warning, contentDescription = "Warning", tint = StatusAlert) },
                    title = { Text(text = "Delete Medicine Reminder?", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = { Text(text = "Are you sure you want to delete the medicine reminder for '${reminderToDelete?.name}'? This action cannot be undone and will stop all associated alarms.", color = TextOnDarkSecondary) },
                    containerColor = SurfaceDark,
                    confirmButton = {
                        Button(
                            onClick = {
                                reminderToDelete?.let { viewModel.deleteReminder(it) }
                                reminderToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusAlert)
                        ) {
                            Text("Delete", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { reminderToDelete = null }) {
                            Text("Cancel", color = TextOnDarkSecondary)
                        }
                    }
                )
            }

            // HISTORY COMPLIANCE LOG ITEM DELETION CONFIRMATION DIALOG
            if (historyIdToDelete != null) {
                AlertDialog(
                    onDismissRequest = { historyIdToDelete = null },
                    icon = { Icon(Icons.Default.Warning, contentDescription = "Warning", tint = StatusAlert) },
                    title = { Text(text = "Delete History Entry?", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = { Text(text = "Are you sure you want to permanently delete this specific medication compliance log entry?", color = TextOnDarkSecondary) },
                    containerColor = SurfaceDark,
                    confirmButton = {
                        Button(
                            onClick = {
                                historyIdToDelete?.let { viewModel.deleteHistory(it) }
                                historyIdToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusAlert)
                        ) {
                            Text("Delete", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { historyIdToDelete = null }) {
                            Text("Cancel", color = TextOnDarkSecondary)
                        }
                    }
                )
            }
        }
    }
}

// ==========================================
// UTILS: TIME FORMATTING
// ==========================================
fun formatTo12Hour(time24: String): String {
    return try {
        val sdf24 = SimpleDateFormat("HH:mm", Locale.getDefault())
        val sdf12 = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val date = sdf24.parse(time24)
        if (date != null) {
            sdf12.format(date)
        } else {
            time24
        }
    } catch (e: Exception) {
        time24
    }
}

// ==========================================
// COMPONENT: LOADING SPLASH SCREEN
// ==========================================
@Composable
fun LoadingSplashScreen() {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    var progress by remember { mutableStateOf(0.0f) }
    LaunchedEffect(Unit) {
        while (progress < 1.0f) {
            delay(50)
            progress += 0.025f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(BackgroundDark, Color(0xFF020617))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            // Animated Pulse Rings Logo representation
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(160.dp)
                    .scale(pulseScale)
                    .alpha(pulseAlpha)
            ) {
                Canvas(modifier = Modifier.size(140.dp)) {
                    drawCircle(
                        color = PrimaryCyan.copy(alpha = 0.25f),
                        style = Stroke(width = 12f)
                    )
                }
                Canvas(modifier = Modifier.size(110.dp)) {
                    drawCircle(
                        color = SecondaryPink.copy(alpha = 0.35f),
                        style = Stroke(width = 8f)
                    )
                }
                // Custom drawn glowing Vector Pill
                Card(
                    modifier = Modifier.size(70.dp),
                    shape = CircleShape,
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.MedicalServices,
                            contentDescription = "Pill Logo",
                            tint = PrimaryCyan,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "PillPulse",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 1.5.sp
                ),
                color = Color.White
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Take medicine on time, every time.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 0.5.sp
                ),
                color = TextOnDarkSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Loading bar
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(180.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = PrimaryCyan,
                    trackColor = SurfaceVariantDark
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Booting Safe Engine... ${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextOnDarkSecondary
                )
            }
        }
    }
}

// ==========================================
// COMPONENT: ALARM OVERLAY SCREEN
// ==========================================
@Composable
fun AlarmOverlayScreen(
    alarmData: ActiveAlarmData,
    onTake: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    var secondsRemaining by remember { mutableStateOf(5) }
    var isRinging by remember { mutableStateOf(false) }

    // Generates ticking & ringing beep sounds on exact interval
    LaunchedEffect(Unit) {
        val toneGenerator = try {
            ToneGenerator(AudioManager.STREAM_ALARM, 100)
        } catch (e: Exception) {
            null
        }

        while (secondsRemaining > 0) {
            // Beep sounds for ticking countdown
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_PIP, 120)
            } catch (e: Exception) {
                Log.e("ToneGenerator", "Failed beep", e)
            }
            delay(1000)
            secondsRemaining--
        }

        isRinging = true
        // Continuous ringing alarms
        while (isRinging) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 300)
            } catch (e: Exception) {
                Log.e("ToneGenerator", "Failed ring", e)
            }
            delay(1500)
        }

        try {
            toneGenerator?.release()
        } catch (e: Exception) {
            // ignore
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isRinging = false
        }
    }

    // Glowing Breathing Background Animation
    val infiniteTransition = rememberInfiniteTransition(label = "glow")
    val crimsonGlowColor by infiniteTransition.animateColor(
        initialValue = Color(0xFF1E1B4B), // Very dark navy-purple
        targetValue = Color(0xFF7F1D1D),  // Crimson red alert
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        ),
        label = "crimson"
    )

    // Animated rotating bell
    val alarmIconRotation by infiniteTransition.animateFloat(
        initialValue = -15f,
        targetValue = 15f,
        animationSpec = infiniteRepeatable(
            animation = tween(150, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rotate"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(crimsonGlowColor),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .statusBarsPadding()
                .padding(24.dp)
        ) {
            // Header Warning
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = "Alert Alarm icon",
                    tint = Color.White,
                    modifier = Modifier
                        .size(80.dp)
                        .scale(1.2f)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "5s REMINDER ALARM",
                    color = Color.White,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        fontSize = 24.sp
                    )
                )
            }

            // Ticking state visualization
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f)
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = "TIME TO TAKE YOUR MEDICINE",
                            color = PrimaryCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = alarmData.medicineName,
                            color = Color.White,
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 34.sp
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        if (alarmData.medicineDetails.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Dosage: ${alarmData.medicineDetails}",
                                color = TextOnDarkSecondary,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Scheduled at ${alarmData.timeString} • ${alarmData.dateString}",
                            color = TextOnDarkSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Ticking state text generator
                val tickStringState = when (secondsRemaining) {
                    5 -> "🚨 TICK"
                    4 -> "🚨 TICK TICK"
                    3 -> "🚨 TICK TICK TICK"
                    2 -> "🚨 TICK TICK TICK TICK"
                    1 -> "⌛ GET READY..."
                    else -> "🔔 RINGING NOW 🔔"
                }

                AnimatedContent(
                    targetState = tickStringState,
                    transitionSpec = {
                        scaleIn() togetherWith scaleOut()
                    },
                    label = "tick_anim"
                ) { tickText ->
                    Text(
                        text = tickText,
                        color = if (secondsRemaining > 0) SecondaryPink else Color.White,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp,
                            fontSize = 28.sp
                        ),
                        textAlign = TextAlign.Center
                    )
                }

                if (secondsRemaining > 0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Alarm triggers exact at count: $secondsRemaining",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .testTag("skip_med_button"),
                    border = androidx.compose.foundation.BorderStroke(2.dp, Color.White.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Skip Icon")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Skip", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onTake,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(60.dp)
                        .testTag("take_med_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusSuccess,
                        contentColor = Color.White
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
                ) {
                    Icon(imageVector = Icons.Default.Check, contentDescription = "Take Icon")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Take", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// COMPONENT: HEADER SECTION
// ==========================================
@Composable
fun HeaderSection(
    reminders: List<MedicineReminder>,
    history: List<MedicineHistory>,
    viewModel: MedicineViewModel,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit
) {
    val sdfDate = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
    val todayStr = sdfDate.format(Date())

    // Adherence counter stats for Today
    val sdfCompare = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val formattedCurrentDate = sdfCompare.format(Date())

    // History items recorded for today
    val todaysHistory = history.filter { it.dateString == formattedCurrentDate }
    val medsTaken = todaysHistory.count { it.status == "TAKEN" }
    val medsMissed = todaysHistory.count { it.status == "MISSED" }

    val activeRemindersCount = reminders.count { it.isEnabled }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = todayStr.uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp
                        ),
                        color = PrimaryCyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Dashboard",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Day/Night switch toggle button with beautiful rotatable/scalable animations
                    val animRotation by animateFloatAsState(
                        targetValue = if (isDarkMode) 360f else 0f,
                        animationSpec = tween(durationMillis = 500, easing = EaseOutBack),
                        label = "theme_rotation"
                    )
                    val animScale by animateFloatAsState(
                        targetValue = if (isDarkMode) 1.1f else 0.9f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "theme_scale"
                    )

                    FilledIconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier
                            .scale(animScale)
                            .size(44.dp)
                            .testTag("theme_toggle"),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = if (isDarkMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = "Toggle Theme",
                            tint = if (isDarkMode) SecondaryPink else PrimaryCyan,
                            modifier = Modifier
                                .rotate(animRotation)
                                .size(22.dp)
                        )
                    }

                    // SIMULATOR BUTTON 🔥 Quick play
                    Card(
                        onClick = {
                            val firstMedName = reminders.firstOrNull { it.isEnabled }?.name ?: "PillPulse Demo"
                            val firstMedDetails = reminders.firstOrNull { it.isEnabled }?.details ?: "Take 1 Capsule instantly"
                            viewModel.simulateAlarm(firstMedName, firstMedDetails)
                        },
                        colors = CardDefaults.cardColors(containerColor = SecondaryPink.copy(alpha = 0.15f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .testTag("simulate_alarm_button")
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FlashOn,
                                contentDescription = "Simulate icon",
                                tint = SecondaryPink,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Instant 🚨",
                                color = SecondaryPink,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Adherence Tracker Stats Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Today Stats
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("TODAY'S INTAKE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "$medsTaken taken / $medsMissed missed",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Active schedules
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("ACTIVE ALARMS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "$activeRemindersCount reminders",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryCyan
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// COMPONENT: BOTTOM BAR
// ==========================================
@Composable
fun BottomNavigationBar(
    currentTab: String,
    onTabSelected: (String) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp
    ) {
        NavigationBarItem(
            selected = currentTab == "reminders",
            onClick = { onTabSelected("reminders") },
            modifier = Modifier.testTag("tab_reminders"),
            icon = {
                Icon(
                    imageVector = if (currentTab == "reminders") Icons.Filled.Notifications else Icons.Outlined.Notifications,
                    contentDescription = "Reminders"
                )
            },
            label = { Text("Reminders", fontWeight = FontWeight.Medium) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
            )
        )

        NavigationBarItem(
            selected = currentTab == "history",
            onClick = { onTabSelected("history") },
            modifier = Modifier.testTag("tab_history"),
            icon = {
                Icon(
                    imageVector = if (currentTab == "history") Icons.Filled.History else Icons.Outlined.History,
                    contentDescription = "History Log"
                )
            },
            label = { Text("History Log", fontWeight = FontWeight.Medium) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
            )
        )

        NavigationBarItem(
            selected = currentTab == "developer",
            onClick = { onTabSelected("developer") },
            modifier = Modifier.testTag("tab_developer"),
            icon = {
                Icon(
                    imageVector = if (currentTab == "developer") Icons.Filled.Person else Icons.Outlined.Person,
                    contentDescription = "Developer"
                )
            },
            label = { Text("Developer", fontWeight = FontWeight.Medium) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
            )
        )
    }
}

// ==========================================
// TAB CONTENT: DEVELOPER PROFILE & FORM
// ==========================================
@Composable
fun DeveloperTab() {
    val coroutineScope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    var isSubmitting by remember { mutableStateOf(false) }
    var submitSuccess by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    var nameError by remember { mutableStateOf(false) }
    var emailError by remember { mutableStateOf(false) }
    var messageError by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = 0.dp, end = 0.dp, top = 8.dp, bottom = 80.dp)
    ) {
        // Profile Card exactly like user screenshot
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header: Avatar "AM" alongside Name and Subheading
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Avatar
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(72.dp)
                                .background(
                                    color = AccentViolet,
                                    shape = CircleShape
                                )
                        ) {
                            Text(
                                text = "AM",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        // Name & Title
                        Column {
                            Text(
                                text = "Abhijit Mandal",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Android Creator & Developer",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentViolet
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Info Card 1: Email Address
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = "Email Icon",
                                tint = AccentViolet,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text(
                                    text = "EMAIL ADDRESS",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "imm.abhijit@gmail.com",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Info Card 2: Instagram Handle
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AlternateEmail,
                                contentDescription = "Instagram Icon",
                                tint = AccentViolet,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text(
                                    text = "INSTAGRAM HANDLE",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "@imm.abhijit",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Info Card 3: HQ Location
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = "Location Icon",
                                tint = AccentViolet,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text(
                                    text = "HQ LOCATION",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Rampurhat, Birbhum, WB",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Contact Section Header
        item {
            Text(
                text = "Contact Support",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        // Contact Form Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Have ideas or run into issues? Submit this form directly powered by Web3Forms API.",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 20.sp
                    )

                    if (submitSuccess) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StatusSuccess.copy(alpha = 0.15f)),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Success",
                                    tint = StatusSuccess
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Submission Successful!",
                                        fontWeight = FontWeight.Bold,
                                        color = StatusSuccess,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Thank you for getting in touch. Your message has been received.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    if (submitError != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StatusAlert.copy(alpha = 0.15f)),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Error,
                                    contentDescription = "Error",
                                    tint = StatusAlert
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Error: $submitError",
                                    fontWeight = FontWeight.Bold,
                                    color = StatusAlert,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // NAME INPUT
                    Column {
                        TextField(
                            value = name,
                            onValueChange = {
                                name = it
                                nameError = false
                            },
                            placeholder = { Text("Your Name", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = "Person",
                                    tint = AccentViolet.copy(alpha = 0.8f)
                                )
                            },
                            isError = nameError,
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                focusedIndicatorColor = AccentViolet,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
                        )
                        if (nameError) {
                            Text("Name is required", color = StatusAlert, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    // EMAIL INPUT
                    Column {
                        TextField(
                            value = email,
                            onValueChange = {
                                email = it
                                emailError = false
                            },
                            placeholder = { Text("Your Email Address", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Email,
                                    contentDescription = "Email",
                                    tint = AccentViolet.copy(alpha = 0.8f)
                                )
                            },
                            isError = emailError,
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                focusedIndicatorColor = AccentViolet,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
                        )
                        if (emailError) {
                            Text("Please enter a valid email", color = StatusAlert, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    // MESSAGE INPUT
                    Column {
                        TextField(
                            value = message,
                            onValueChange = {
                                message = it
                                messageError = false
                            },
                            placeholder = { Text("Message details", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            leadingIcon = {
                                // Info/details icon
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = "Info",
                                    tint = AccentViolet.copy(alpha = 0.8f),
                                    modifier = Modifier.padding(bottom = 56.dp) // align top-ish
                                )
                            },
                            isError = messageError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                focusedIndicatorColor = AccentViolet,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            maxLines = 6
                        )
                        if (messageError) {
                            Text("Message cannot be blank", color = StatusAlert, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // SUBMIT BUTTON
                    Button(
                        onClick = {
                            nameError = name.isBlank()
                            emailError = email.isBlank() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()
                            messageError = message.isBlank()

                            if (!nameError && !emailError && !messageError) {
                                coroutineScope.launch {
                                    isSubmitting = true
                                    submitError = null
                                    submitSuccess = false

                                    val result = Web3FormsSubmitter.submitForm(name, email, message)
                                    isSubmitting = false
                                    result.fold(
                                        onSuccess = {
                                            submitSuccess = true
                                            name = ""
                                            email = ""
                                            message = ""
                                        },
                                        onFailure = { error ->
                                            submitError = error.message ?: "An unexpected error occurred."
                                        }
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("submit_contact_button"),
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentViolet,
                            contentColor = Color.White,
                            disabledContainerColor = AccentViolet.copy(alpha = 0.5f)
                        )
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Send,
                                contentDescription = "Send Message",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send Message", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// TAB CONTENT: REMINDERS LIST
// ==========================================
@Composable
fun RemindersListTab(
    reminders: List<MedicineReminder>,
    onToggle: (MedicineReminder) -> Unit,
    onEdit: (MedicineReminder) -> Unit,
    onDelete: (MedicineReminder) -> Unit
) {
    if (reminders.isEmpty()) {
        EmptyRemindersState()
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 0.dp, end = 0.dp, top = 8.dp, bottom = 80.dp)
        ) {
            item {
                Text(
                    text = "My Scheduled Dosages",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            items(reminders, key = { it.id }) { reminder ->
                ReminderCardItem(
                    reminder = reminder,
                    onToggle = { onToggle(reminder) },
                    onEdit = { onEdit(reminder) },
                    onDelete = { onDelete(reminder) }
                )
            }
        }
    }
}

@Composable
fun EmptyRemindersState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.MedicalServices,
            contentDescription = "No medicines active",
            tint = TextOnDarkSecondary.copy(alpha = 0.3f),
            modifier = Modifier.size(80.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No Dosage Alarms Active",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Setup your first medicine reminder tracking with customizable dates and alert times. Tap '+' below.",
            color = TextOnDarkSecondary,
            textAlign = TextAlign.Center,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

@Composable
fun ReminderCardItem(
    reminder: MedicineReminder,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (reminder.isEnabled) SurfaceDark else SurfaceDark.copy(alpha = 0.5f)
        ),
        border = if (reminder.isEnabled) {
            androidx.compose.foundation.BorderStroke(1.dp, PrimaryCyan.copy(alpha = 0.3f))
        } else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                color = if (reminder.isEnabled) PrimaryCyan.copy(alpha = 0.15f) else SurfaceVariantDark,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MedicalServices,
                            contentDescription = "Pill icon",
                            tint = if (reminder.isEnabled) PrimaryCyan else TextOnDarkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = reminder.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textDecoration = if (reminder.isEnabled) null else androidx.compose.ui.text.style.TextDecoration.LineThrough
                            ),
                            color = if (reminder.isEnabled) Color.White else TextOnDarkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (reminder.details.isNotBlank()) {
                            Text(
                                text = reminder.details,
                                fontSize = 13.sp,
                                color = TextOnDarkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Switch, Edit and Delete operations
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Switch(
                        checked = reminder.isEnabled,
                        onCheckedChange = { onToggle() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryCyan,
                            uncheckedThumbColor = TextOnDarkSecondary,
                            uncheckedTrackColor = SurfaceVariantDark
                        )
                    )

                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Reminder",
                            tint = PrimaryCyan.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete Reminder",
                            tint = StatusAlert.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = SurfaceVariantDark.copy(alpha = 0.4f)
            )

            // Reminder schedule detail rows (Time, Multiple selected Dates)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Alarm time
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = "Time",
                        tint = if (reminder.isEnabled) PrimaryCyan else TextOnDarkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = formatTo12Hour(reminder.timeString),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = if (reminder.isEnabled) Color.White else TextOnDarkSecondary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    // Notification warning indicator
                    Text(
                        text = "(${reminder.minutesBeforeNotification}m before info)",
                        fontSize = 11.sp,
                        color = TextOnDarkSecondary
                    )
                }

                // Dates count / list bubble
                val dateList = reminder.datesList.split(",").filter { it.isNotBlank() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(
                            color = if (reminder.isEnabled) SecondaryPink.copy(alpha = 0.12f) else SurfaceVariantDark,
                            shape = RoundedCornerShape(20.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = "Dates Schedule",
                        tint = if (reminder.isEnabled) SecondaryPink else TextOnDarkSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (dateList.size == 1) "Single Date" else "${dateList.size} Days selected",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (reminder.isEnabled) SecondaryPink else TextOnDarkSecondary
                    )
                }
            }

            // Expose the raw dates string for helpful visual tracking
            val truncatedDatesDisplay = reminder.datesList.replace(",", " • ")
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Target dates: $truncatedDatesDisplay",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = TextOnDarkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ==========================================
// TAB CONTENT: HISTORY LOG LIST
// ==========================================
@Composable
fun HistoryListTab(
    history: List<MedicineHistory>,
    onDeleteHistory: (Int) -> Unit
) {
    if (history.isEmpty()) {
        EmptyHistoryState()
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 0.dp, end = 0.dp, top = 8.dp, bottom = 80.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Medicine Compliance Log",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    val takenCount = history.count { it.status == "TAKEN" }
                    val percent = if (history.isNotEmpty()) (takenCount * 100) / history.size else 0
                    Text(
                        text = "Overall Adherence: $percent%",
                        color = if (percent > 70) StatusSuccess else StatusWarning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            items(history, key = { it.id }) { historyItem ->
                HistoryCardItem(
                    item = historyItem,
                    onDelete = { onDeleteHistory(historyItem.id) }
                )
            }
        }
    }
}

@Composable
fun EmptyHistoryState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.History,
            contentDescription = "No logs recorded",
            tint = TextOnDarkSecondary.copy(alpha = 0.3f),
            modifier = Modifier.size(80.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Compliance Log is Empty",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Your logs are generated automatically when confirming or skipping scheduled alarms.",
            color = TextOnDarkSecondary,
            textAlign = TextAlign.Center,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

@Composable
fun HistoryCardItem(
    item: MedicineHistory,
    onDelete: () -> Unit
) {
    val sdfDate = SimpleDateFormat("MMM d, yyyy 'at' hh:mm a", Locale.getDefault())
    val formattedTakenAt = sdfDate.format(Date(item.actionTimestamp))

    val statusColor = if (item.status == "TAKEN") StatusSuccess else StatusAlert
    val statusText = if (item.status == "TAKEN") "TAKEN ON TIME" else "MISSED / SKIPPED"
    val icon = if (item.status == "TAKEN") Icons.Default.CheckCircle else Icons.Default.Error

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Status icon ring
                Box(contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(36.dp)) {
                        drawCircle(color = statusColor.copy(alpha = 0.15f))
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = item.status,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = item.medicineName,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Logged: $formattedTakenAt",
                        fontSize = 11.sp,
                        color = TextOnDarkSecondary
                    )
                    Text(
                        text = "Target sched: ${item.dateString} @ ${formatTo12Hour(item.scheduledTimeString)}",
                        fontSize = 11.sp,
                        color = TextOnDarkSecondary.copy(alpha = 0.8f)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = statusColor.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontWeight = FontWeight.Black,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete Log Entry",
                        tint = TextOnDarkSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

// ==========================================
// COMPONENT: ADD REMINDER DIALOG (BOTTOM SHEET STYLE)
// ==========================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddReminderDialog(
    existingReminder: MedicineReminder? = null,
    onDismiss: () -> Unit,
    onConfirm: (name: String, details: String, time: String, dates: String, minutesBefore: Int) -> Unit
) {
    var name by remember { mutableStateOf(existingReminder?.name ?: "") }
    var details by remember { mutableStateOf(existingReminder?.details ?: "") }

    // Parse existing time if available
    val parsedHour = if (existingReminder != null) {
        existingReminder.timeString.substringBefore(":").toIntOrNull() ?: 8
    } else {
        8
    }
    val parsedMinute = if (existingReminder != null) {
        existingReminder.timeString.substringAfter(":").toIntOrNull() ?: 0
    } else {
        0
    }
    val parsedIsAm = parsedHour < 12
    val parsedHour12 = when {
        parsedHour == 0 -> 12
        parsedHour > 12 -> parsedHour - 12
        else -> parsedHour
    }

    // Custom time state spinner values in 12H format
    var hour12 by remember { mutableIntStateOf(parsedHour12) }
    var minute by remember { mutableIntStateOf(parsedMinute) }
    var isAm by remember { mutableStateOf(parsedIsAm) }

    // Pre-calculated target dates logic
    val availableDates = remember {
        val list = mutableListOf<String>()
        val sdf = SimpleDateFormat("yyyy-MM-DD", Locale.getDefault())
        val calendar = Calendar.getInstance()
        val formattedSdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        
        for (i in 0 until 14) { // Let users select from next 14 days
            list.add(formattedSdf.format(calendar.time))
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        list
    }

    val selectedDates = remember {
        val list = mutableStateListOf<String>()
        if (existingReminder != null) {
            existingReminder.datesList.split(",").filter { it.isNotBlank() }.forEach { list.add(it) }
        }
        list
    }

    // Error handling
    var nameError by remember { mutableStateOf(false) }
    var dateError by remember { mutableStateOf(false) }

    // Notification before state (minutes trigger offset)
    var minutesBeforeNotification by remember { mutableIntStateOf(existingReminder?.minutesBeforeNotification ?: 5) }

    // Add first date by default to avoid empty state
    LaunchedEffect(Unit) {
        if (existingReminder == null && availableDates.isNotEmpty() && selectedDates.isEmpty()) {
            selectedDates.add(availableDates[0])
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingReminder != null) "Edit Medication Alarm schedule" else "Create Medication Alarm schedule",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        containerColor = SurfaceDark,
        confirmButton = {
            Button(
                onClick = {
                    nameError = name.isBlank()
                    dateError = selectedDates.isEmpty()

                    if (!nameError && !dateError) {
                        val hour24 = when {
                            isAm && hour12 == 12 -> 0
                            isAm -> hour12
                            !isAm && hour12 == 12 -> 12
                            else -> hour12 + 12
                        }
                        val formattedTime = String.format(Locale.getDefault(), "%02d:%02d", hour24, minute)
                        val sortedSelectedDates = selectedDates.sorted()
                        val datesStringList = sortedSelectedDates.joinToString(",")
                        onConfirm(name, details, formattedTime, datesStringList, minutesBeforeNotification)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryCyan),
                modifier = Modifier.testTag("submit_reminder_button")
            ) {
                Text(
                    text = if (existingReminder != null) "Save Changes" else "Setup Alarm",
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextOnDarkSecondary)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // NAME
                item {
                    Column {
                        Text("Medicine Name", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        TextField(
                            value = name,
                            onValueChange = {
                                name = it
                                if (it.isNotBlank()) nameError = false
                            },
                            placeholder = { Text("e.g. Paracetamol, Vitamin D", color = TextOnDarkSecondary) },
                            isError = nameError,
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = SurfaceVariantDark,
                                unfocusedContainerColor = SurfaceVariantDark,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                errorContainerColor = SurfaceVariantDark
                            ),
                            singleLine = true
                        )
                        if (nameError) {
                            Text("Name is required", color = StatusAlert, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }

                // DETAILS
                item {
                    Column {
                        Text("Details / Dosage Info", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        TextField(
                            value = details,
                            onValueChange = { details = it },
                            placeholder = { Text("e.g. 1 Tablet after meal", color = TextOnDarkSecondary) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = SurfaceVariantDark,
                                unfocusedContainerColor = SurfaceVariantDark,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            singleLine = true
                        )
                    }
                }

                // CUSTOM CONCURRENT TIME CHOOSER
                item {
                    Column {
                        Text("Select Alarm Time", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceVariantDark),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Hours 12H spinner simple chooser
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        onClick = { if (hour12 < 12) hour12++ else hour12 = 1 },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.KeyboardArrowUp, contentDescription = "Up Hour", tint = PrimaryCyan)
                                    }
                                    Text(
                                        text = String.format(Locale.getDefault(), "%02d", hour12),
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                    IconButton(
                                        onClick = { if (hour12 > 1) hour12-- else hour12 = 12 },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.KeyboardArrowDown, contentDescription = "Down Hour", tint = PrimaryCyan)
                                    }
                                }

                                Text(
                                    text = ":",
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )

                                // Minute spinner simple chooser
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        onClick = { if (minute < 59) minute++ else minute = 0 },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.KeyboardArrowUp, contentDescription = "Up Minute", tint = PrimaryCyan)
                                    }
                                    Text(
                                        text = String.format(Locale.getDefault(), "%02d", minute),
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                    IconButton(
                                        onClick = { if (minute > 0) minute-- else minute = 59 },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.KeyboardArrowDown, contentDescription = "Down Minute", tint = PrimaryCyan)
                                    }
                                }

                                Spacer(modifier = Modifier.width(20.dp))

                                // AM/PM Selector Columns
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isAm) PrimaryCyan else SurfaceDark)
                                            .clickable { isAm = true }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("AM", fontWeight = FontWeight.Bold, color = if (isAm) Color.White else TextOnDarkSecondary, fontSize = 12.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (!isAm) PrimaryCyan else SurfaceDark)
                                            .clickable { isAm = false }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("PM", fontWeight = FontWeight.Bold, color = if (!isAm) Color.White else TextOnDarkSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // ADVANCED: NOTIFICATION OFFSET CHOPPER
                item {
                    Column {
                        Text("Pre-Notification offset (Minutes before)", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf(5, 10, 15, 30).forEach { mins ->
                                FilterChip(
                                    selected = minutesBeforeNotification == mins,
                                    onClick = { minutesBeforeNotification = mins },
                                    label = { Text("$mins mins") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimaryCyan,
                                        selectedLabelColor = Color.White,
                                        containerColor = SurfaceVariantDark,
                                        labelColor = TextOnDarkSecondary
                                    )
                                )
                            }
                        }
                        Text(
                            text = "Standard notification fires $minutesBeforeNotification minutes before. Hard 5s alarm fires exact on time.",
                            fontSize = 11.sp,
                            color = TextOnDarkSecondary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                // MULTIPLE SELECT DATE CHIPS CHOOSE BOARD
                item {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Select Dates (Multiple possible)", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                            Text(
                                text = "${selectedDates.size} selected",
                                fontSize = 12.sp,
                                color = SecondaryPink,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        if (dateError) {
                            Text("Please choose at least one target date", color = StatusAlert, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        // Horizontal scrolls day listings
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceVariantDark.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    "Toggle dates to schedule specific alarms:",
                                    fontSize = 11.sp,
                                    color = TextOnDarkSecondary,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    availableDates.forEachIndexed { idx, dateText ->
                                        val isSelected = selectedDates.contains(dateText)
                                        // Visual Formatting (Month name and day number)
                                        val displayLabel = try {
                                            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                                            val formatter = SimpleDateFormat("MMM dd", Locale.getDefault())
                                            parser.parse(dateText)?.let { formatter.format(it) } ?: dateText
                                        } catch (e: Exception) {
                                            dateText
                                        }

                                        val chipColor = if (isSelected) SecondaryPink else SurfaceVariantDark
                                        val textColor = if (isSelected) Color.White else TextOnDarkSecondary

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(chipColor)
                                                .clickable {
                                                    if (isSelected) {
                                                        // Prevent removing the last one to avoid fully empty states
                                                        if (selectedDates.size > 1) {
                                                            selectedDates.remove(dateText)
                                                        }
                                                    } else {
                                                        selectedDates.add(dateText)
                                                        dateError = false
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (idx == 0) "Today ($displayLabel)" else displayLabel,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = textColor
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}
