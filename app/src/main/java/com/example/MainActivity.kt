package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.example.service.ListeningState
import com.example.service.ListeningStateManager
import com.example.ui.AppDestination
import com.example.ui.DoubtSenseApp
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AppPreferencesManager
import com.example.util.ExportReminderManager
import com.example.util.NotificationHelper
import com.example.util.VoiceTargetSection
import com.example.util.configureAppCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SHORTCUT_ACTION = "extra_shortcut_action"
        const val ACTION_SHORTCUT_NEW_DOUBT = "NEW_DOUBT"
        const val ACTION_SHORTCUT_VIEW_HISTORY = "VIEW_HISTORY"
        const val ACTION_SHORTCUT_OPEN_SETTINGS = "OPEN_SETTINGS"
        const val EXTRA_AUTO_START_VOICE = "extra_auto_start_voice"
        const val EXTRA_WAKE_WORD_TRIGGERED = "extra_wake_word_triggered"
        const val EXTRA_WAKE_NICKNAME = "extra_wake_nickname"
        const val EXTRA_WAKE_INLINE_QUERY = "extra_wake_inline_query"
        const val EXTRA_WAKE_TARGET_SECTION = "extra_wake_target_section"
        const val EXTRA_WAKE_FROM_LOCKED = "extra_wake_from_locked"
        const val EXTRA_DISPLAY_LOCKED_ANSWER = "extra_display_locked_answer"
        const val EXTRA_RESUME_WAKE_STANDBY = "extra_resume_wake_standby"
    }

    private var targetDoubtId by mutableStateOf<Long?>(null)
    private var openHistoryTrigger by mutableIntStateOf(0)
    private var shortcutDestination by mutableStateOf<AppDestination?>(null)
    private var shortcutTrigger by mutableIntStateOf(0)
    private var autoStartVoiceTrigger by mutableIntStateOf(0)
    private var wakeWordTrigger by mutableIntStateOf(0)
    private var wakeTargetDestination by mutableStateOf<AppDestination?>(null)
    private var displayLockedAnswerDoubtId by mutableStateOf<Long?>(null)
    private var displayLockedAnswerTrigger by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory App Check initialization with launch intent
        configureAppCheck(this, intent)

        // STEP 2: Initialize preferences, notification channels, repository, TTS engine, and export reminders
        AppPreferencesManager.init(this)
        NotificationHelper.createNotificationChannels(this)
        ListeningStateManager.initRepository(this)
        ExportReminderManager.init(this)
        ExportReminderManager.schedulePeriodicCheck(this)
        com.example.util.TtsManager.init(this)

        lifecycleScope.launch(Dispatchers.IO) {
            if (AppPreferencesManager.autoCleanup30Days.value) {
                ListeningStateManager.getRepository(applicationContext).deleteOlderThanDays(30)
            }
            ExportReminderManager.checkAndNotifyIfDue(applicationContext)
        }

        // STEP 3: Handle notification click & app shortcut / widget / wake launch extras
        extractLaunchExtrasFromIntent(intent)

        enableEdgeToEdge()

        setContent {
            val themeMode by AppPreferencesManager.themeMode.collectAsState()
            MyApplicationTheme(themeMode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DoubtSenseApp(
                        targetDoubtId = targetDoubtId,
                        openHistoryTrigger = openHistoryTrigger,
                        initialDestination = shortcutDestination,
                        shortcutTrigger = shortcutTrigger,
                        autoStartVoiceTrigger = autoStartVoiceTrigger,
                        wakeWordTrigger = wakeWordTrigger,
                        wakeTargetDestination = wakeTargetDestination,
                        displayLockedAnswerDoubtId = displayLockedAnswerDoubtId,
                        displayLockedAnswerTrigger = displayLockedAnswerTrigger
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ListeningStateManager.setUiInForeground(true)
    }

    override fun onStop() {
        ListeningStateManager.setUiInForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractLaunchExtrasFromIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun applyLockScreenVisibility(allowWhenLocked: Boolean, turnScreenOnNow: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(allowWhenLocked)
            setTurnScreenOn(turnScreenOnNow)
        } else {
            if (allowWhenLocked) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
            if (turnScreenOnNow) {
                window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
            }
        }
        if (turnScreenOnNow) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun extractLaunchExtrasFromIntent(intent: Intent?) {
        val doubtId = intent?.getLongExtra(NotificationHelper.EXTRA_DOUBT_ID, -1L) ?: -1L
        if (doubtId > 0) {
            targetDoubtId = doubtId
            ListeningStateManager.selectDoubtById(doubtId, this)
        }
        val shouldOpenHistory = intent?.getBooleanExtra(NotificationHelper.EXTRA_OPEN_HISTORY, false) == true
        if (shouldOpenHistory) {
            openHistoryTrigger++
        }
        val shortcutAction = intent?.getStringExtra(EXTRA_SHORTCUT_ACTION)
        when (shortcutAction) {
            ACTION_SHORTCUT_NEW_DOUBT -> {
                shortcutDestination = AppDestination.ANSWER_ENGINE
                shortcutTrigger++
            }
            ACTION_SHORTCUT_VIEW_HISTORY -> {
                shortcutDestination = AppDestination.HISTORY
                shortcutTrigger++
            }
            ACTION_SHORTCUT_OPEN_SETTINGS -> {
                shortcutDestination = AppDestination.SETTINGS
                shortcutTrigger++
            }
        }
        if (intent?.getBooleanExtra(EXTRA_AUTO_START_VOICE, false) == true) {
            shortcutDestination = AppDestination.ANSWER_ENGINE
            shortcutTrigger++
            autoStartVoiceTrigger++
        }
        val isWakeTriggered = intent?.getBooleanExtra(EXTRA_WAKE_WORD_TRIGGERED, false) == true ||
            intent?.action == Intent.ACTION_ASSIST
        if (isWakeTriggered) {
            val sectionRaw = intent?.getStringExtra(EXTRA_WAKE_TARGET_SECTION)
            val targetSection = sectionRaw?.let { raw ->
                runCatching { VoiceTargetSection.valueOf(raw) }.getOrNull()
            } ?: AppPreferencesManager.preferredVoiceSection.value
            val dest = if (targetSection == VoiceTargetSection.ANSWERS) {
                AppDestination.ANSWER_ENGINE
            } else {
                AppDestination.CONVERSATION
            }
            wakeTargetDestination = dest
            shortcutDestination = dest
            shortcutTrigger++
            wakeWordTrigger++
            if (intent?.action == Intent.ACTION_ASSIST && intent.getBooleanExtra(EXTRA_WAKE_WORD_TRIGGERED, false).not()) {
                val nick = intent.getStringExtra(EXTRA_WAKE_NICKNAME).orEmpty().ifBlank { AppPreferencesManager.wakeNickname.value }
                val inline = intent.getStringExtra(EXTRA_WAKE_INLINE_QUERY).orEmpty()
                ListeningStateManager.handleWakeLaunchInApp(this, inline, nick, targetSection)
            }
        }

        val displayLockedAnswer = intent?.getBooleanExtra(EXTRA_DISPLAY_LOCKED_ANSWER, false) == true
        if (displayLockedAnswer && doubtId > 0L) {
            NotificationHelper.cancelDoubtNotification(this, doubtId)
            displayLockedAnswerDoubtId = doubtId
            displayLockedAnswerTrigger++
        }

        val resumeWakeStandby = intent?.getBooleanExtra(EXTRA_RESUME_WAKE_STANDBY, false) == true
        if (resumeWakeStandby) {
            AppPreferencesManager.setWakeWordEnabled(this, true)
            if (ListeningStateManager.hasRecordAudioPermission(this)) {
                ListeningStateManager.startWakeWordStandby(this)
            }
        }

        val lockScreenAllowed = AppPreferencesManager.lockScreenAccessEnabled.value || displayLockedAnswer
        val hasActiveLockMicOrWake = AppPreferencesManager.wakeWordEnabled.value ||
            ListeningStateManager.answerMicActive.value ||
            ListeningStateManager.listeningState.value != ListeningState.IDLE ||
            isWakeTriggered ||
            displayLockedAnswer
        val fromLocked = intent?.getBooleanExtra(EXTRA_WAKE_FROM_LOCKED, false) == true
        applyLockScreenVisibility(
            allowWhenLocked = lockScreenAllowed && hasActiveLockMicOrWake,
            turnScreenOnNow = lockScreenAllowed && (isWakeTriggered || fromLocked || displayLockedAnswer)
        )
    }

    override fun onDestroy() {
        ListeningStateManager.setUiInForeground(false)
        val keepTtsAlive = isChangingConfigurations ||
            ListeningStateManager.isBackgroundServiceNeeded() ||
            com.example.util.TtsManager.isSpeaking.value
        if (!keepTtsAlive) {
            com.example.util.TtsManager.shutdown()
        }
        super.onDestroy()
    }
}
