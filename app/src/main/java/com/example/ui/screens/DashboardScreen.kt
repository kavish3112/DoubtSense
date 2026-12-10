package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import com.example.util.DocumentExportHelper
import com.example.util.ExportDocumentFormat
import com.example.util.ShareHelper
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.DoubtItem
import com.example.data.remote.CloudSyncManager
import com.example.data.remote.CloudSyncUiState
import com.example.data.remote.GoogleAuthHelper
import com.example.data.remote.GoogleSignInOutcome
import com.example.service.ChatTurnHighlightState
import com.example.service.ChatVoiceInputState
import com.example.service.ListeningState
import com.example.service.ListeningStateManager
import com.example.service.LiveChatTurn
import com.example.ai.OperatingModeController
import com.example.ui.components.AgentExplanationCard
import com.example.ui.components.ClarificationQuestionsPanel
import com.example.ui.components.DoubtCard
import com.example.ui.components.LearningGapRecommendationCard
import com.example.ui.components.OperatingModeSelectorCard
import com.example.ui.components.ThreadDoubtsSummaryPanel
import com.example.ui.components.UncertaintyGauge
import com.example.ui.components.UnderstandingCheckCard
import com.example.ui.components.WakeWordLiveBadge
import com.example.ui.components.WakeWordPulseOrb
import com.example.ui.components.WaveformVisualizer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.RoseError
import com.example.ui.theme.Slate950
import com.example.util.AppPreferencesManager
import com.example.util.BatteryMonitor
import com.example.util.ClipboardHelper
import com.example.util.ConversationSummaryFormatter
import com.example.util.ConversationSummaryStyle
import com.example.util.DoubtSegmentHighlighter
import com.example.util.VoiceTargetSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onOpenRealtimeHighlighter: () -> Unit = {},
    onOpenClassroomDashboard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listeningState by ListeningStateManager.listeningState.collectAsState()
    val conversationHistory by ListeningStateManager.conversationHistory.collectAsState()
    val liveChatTurns by ListeningStateManager.liveChatTurns.collectAsState()
    val liveDoubtAlert by ListeningStateManager.liveDoubtAlert.collectAsState()
    val threadDoubts by ListeningStateManager.threadDoubts.collectAsState()
    val selectedDoubtForDetail by ListeningStateManager.selectedDoubtForDetail.collectAsState()
    val chatVoiceState by ListeningStateManager.chatVoiceInputState.collectAsState()
    val handsFreeVoiceMode by ListeningStateManager.handsFreeVoiceMode.collectAsState()
    val latestDoubt by ListeningStateManager.latestDetectedDoubt.collectAsState()
    val isAnalyzing by ListeningStateManager.isAnalyzing.collectAsState()
    val statusMessage by ListeningStateManager.statusMessage.collectAsState()
    val repository = remember { ListeningStateManager.getRepository(context) }
    val hasStoredDoubts by remember(repository) {
        repository.allDoubts.map { it.isNotEmpty() }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val autoReadAloud by ListeningStateManager.autoReadAloud.collectAsState()
    val factCheckingMode by ListeningStateManager.factCheckingMode.collectAsState()
    val cloudSyncState by CloudSyncManager.syncState.collectAsState()
    val batterySaverPref by AppPreferencesManager.batterySaverMode.collectAsState()
    val powerSaverPref by AppPreferencesManager.powerSaverMode.collectAsState()
    val wakePowerPolicy by ListeningStateManager.wakePowerPolicy.collectAsState()
    var isSystemPowerSaveMode by remember { mutableStateOf(false) }
    val batterySaverActive = batterySaverPref ||
        powerSaverPref ||
        wakePowerPolicy.isPowerSaverThrottled ||
        isSystemPowerSaveMode
    val wakeNickname by AppPreferencesManager.wakeNickname.collectAsState()
    val wakeWordEnabled by AppPreferencesManager.wakeWordEnabled.collectAsState()
    val preferredVoiceSection by AppPreferencesManager.preferredVoiceSection.collectAsState()
    val lockScreenAccessEnabled by AppPreferencesManager.lockScreenAccessEnabled.collectAsState()
    val wakeStandbyActive by ListeningStateManager.wakeStandbyActive.collectAsState()
    val answerMicActive by ListeningStateManager.answerMicActive.collectAsState()
    val wakeActivationBanner by ListeningStateManager.wakeActivationBanner.collectAsState()
    val operatingMode by OperatingModeController.activeMode.collectAsState()
    val conversationScope by OperatingModeController.conversationScope.collectAsState()
    val universalConsentGranted by OperatingModeController.universalConsentGranted.collectAsState()
    val classroomConsentGranted by OperatingModeController.classroomConsentGranted.collectAsState()
    val latestLearningGap by ListeningStateManager.latestLearningGap.collectAsState()
    val latestAgentDecision by ListeningStateManager.latestAgentDecision.collectAsState()
    val latestInterventionHelpful by ListeningStateManager.latestInterventionHelpful.collectAsState()
    val activeUnderstandingPrompt by ListeningStateManager.activeUnderstandingPrompt.collectAsState()
    val latestAssessmentEvaluation by ListeningStateManager.latestAssessmentEvaluation.collectAsState()

    var manualInputText by remember { mutableStateOf("") }
    var pendingHandsFreeActivation by remember { mutableStateOf(false) }
    var pendingDirectRecordingActivation by remember { mutableStateOf(false) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    LaunchedEffect(Unit) {
        isSystemPowerSaveMode = withContext(Dispatchers.IO) {
            BatteryMonitor.getBatteryStatus(context).isPowerSaveMode
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ListeningStateManager.hasRecordAudioPermission(context)
                ListeningStateManager.refreshChatMicPermissionState(context)
                ListeningStateManager.refreshWakePowerPolicy(context)
                coroutineScope.launch {
                    val powerSave = withContext(Dispatchers.IO) {
                        BatteryMonitor.getBatteryStatus(context).isPowerSaveMode
                    }
                    isSystemPowerSaveMode = powerSave
                }
                if (AppPreferencesManager.wakeWordEnabled.value &&
                    ListeningStateManager.hasRecordAudioPermission(context) &&
                    ListeningStateManager.listeningState.value == ListeningState.IDLE &&
                    !ListeningStateManager.answerMicActive.value &&
                    !ListeningStateManager.wakeStandbyActive.value
                ) {
                    ListeningStateManager.startWakeWordStandby(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    fun ensureNotificationPermissionPrompted() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val micGranted = permissions[Manifest.permission.RECORD_AUDIO] == true
        hasMicPermission = micGranted
        if (micGranted) {
            ListeningStateManager.refreshChatMicPermissionState(context)
            ListeningStateManager.startListening(context)
        } else {
            val showRationale = findHostActivity(context)?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
            } ?: true
            ListeningStateManager.onChatMicPermissionResult(
                granted = false,
                shouldShowRationale = showRationale,
                context = context,
                startImmediately = false
            )
        }
    }

    val chatMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { micGranted ->
        hasMicPermission = micGranted
        if (micGranted) {
            val enableHandsFree = pendingHandsFreeActivation
            val startDirectRecording = pendingDirectRecordingActivation
            pendingHandsFreeActivation = false
            pendingDirectRecordingActivation = false
            when {
                enableHandsFree -> ListeningStateManager.setHandsFreeVoiceMode(true, context)
                startDirectRecording -> ListeningStateManager.startDirectAudioRecording(context)
                else -> ListeningStateManager.onChatMicPermissionResult(
                    granted = true,
                    shouldShowRationale = true,
                    context = context,
                    startImmediately = true
                )
            }
        } else {
            pendingHandsFreeActivation = false
            pendingDirectRecordingActivation = false
            val showRationale = findHostActivity(context)?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
            } ?: true
            ListeningStateManager.onChatMicPermissionResult(
                granted = false,
                shouldShowRationale = showRationale,
                context = context,
                startImmediately = false
            )
        }
    }

    val wakeMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val micGranted = permissions[Manifest.permission.RECORD_AUDIO] == true
        hasMicPermission = micGranted
        if (micGranted) {
            AppPreferencesManager.setWakeWordEnabled(context, true)
            ListeningStateManager.startWakeWordStandby(context)
        } else {
            AppPreferencesManager.setWakeWordEnabled(context, false)
            val showRationale = findHostActivity(context)?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
            } ?: true
            ListeningStateManager.onChatMicPermissionResult(
                granted = false,
                shouldShowRationale = showRationale,
                context = context,
                startImmediately = false
            )
        }
    }

    suspend fun loadCurrentSessionDoubts(): List<DoubtItem> = withContext(Dispatchers.IO) {
        val stored = repository.getAllDoubtsOnce()
        val latest = latestDoubt
        if (latest != null) {
            listOf(latest) + stored.filter { it.id != latest.id }.take(4)
        } else {
            stored.take(5)
        }
    }

    fun liveSessionSnapshotList() = listOfNotNull(ListeningStateManager.getLiveSessionAnalysisSnapshot())

    val saveLiveSessionTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { targetUri ->
        if (targetUri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                DocumentExportHelper.writeExportToUri(
                    context = context,
                    targetUri = targetUri,
                    conversationTurns = conversationHistory,
                    doubts = loadCurrentSessionDoubts(),
                    format = ExportDocumentFormat.STRUCTURED_TEXT,
                    documentTitle = "DoubtSense Live Session & Analysis",
                    sessions = liveSessionSnapshotList()
                )
            }
        }
    }

    val saveLiveSessionPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { targetUri ->
        if (targetUri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                DocumentExportHelper.writeExportToUri(
                    context = context,
                    targetUri = targetUri,
                    conversationTurns = conversationHistory,
                    doubts = loadCurrentSessionDoubts(),
                    format = ExportDocumentFormat.PDF,
                    documentTitle = "DoubtSense Live Session & Analysis",
                    sessions = liveSessionSnapshotList()
                )
            }
        }
    }

    var isSummaryManuallyOpen by remember { mutableStateOf(false) }
    var sidePanelDismissedByUser by remember { mutableStateOf(false) }
    var showConversationSummaryDialog by remember { mutableStateOf(false) }
    var summaryStyle by remember { mutableStateOf(ConversationSummaryStyle.CLEAN_TEXT) }
    var summaryCopied by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp
        val showWideSidePanel = isWideScreen &&
            (isSummaryManuallyOpen || (threadDoubts.isNotEmpty() && !sidePanelDismissedByUser))
        val showCompactFloatingPanel = !isWideScreen && isSummaryManuallyOpen

        BackHandler(enabled = showCompactFloatingPanel) {
            isSummaryManuallyOpen = false
        }

        val toggleSummaryPanel = {
            if (isWideScreen) {
                if (showWideSidePanel) {
                    isSummaryManuallyOpen = false
                    sidePanelDismissedByUser = true
                } else {
                    isSummaryManuallyOpen = true
                    sidePanelDismissedByUser = false
                }
            } else {
                isSummaryManuallyOpen = !isSummaryManuallyOpen
            }
        }

        Row(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 16.dp)
                    .testTag("dashboard_lazy_column"),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            // App Branding Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.doubtsense_logo),
                        contentDescription = "DoubtSense Logo",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "DoubtSense",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        )
                        Text(
                            text = "Context-Aware Doubt Detection",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = ElectricCyan,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { ListeningStateManager.setFactCheckingMode(!factCheckingMode, context) },
                        color = if (factCheckingMode) EmeraldSuccess.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            1.dp,
                            if (factCheckingMode) EmeraldSuccess.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.testTag("fact_check_status_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = if (factCheckingMode) "Fact-Checking Mode enabled" else "Fact-Checking Mode disabled",
                                tint = if (factCheckingMode) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (factCheckingMode) "Verified" else "Verify Off",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (factCheckingMode) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    Surface(
                        onClick = { ListeningStateManager.setAutoReadAloud(!autoReadAloud) },
                        color = if (autoReadAloud) ElectricCyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            1.dp,
                            if (autoReadAloud) ElectricCyan.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.testTag("auto_tts_toggle_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (autoReadAloud) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                contentDescription = if (autoReadAloud) "Auto-TTS enabled" else "Auto-TTS muted",
                                tint = if (autoReadAloud) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (autoReadAloud) "TTS On" else "TTS Off",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (autoReadAloud) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    // Status Indicator Pill
                    StatusPill(listeningState = listeningState, isAnalyzing = isAnalyzing)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Cross-device Firestore Sync Status Pill
            val syncTint = when (cloudSyncState) {
                is CloudSyncUiState.Synced -> EmeraldSuccess
                is CloudSyncUiState.Syncing -> ElectricCyan
                is CloudSyncUiState.Error -> RoseError
                is CloudSyncUiState.OfflinePaused -> AmberWarning
                CloudSyncUiState.SignedOut -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val syncLabel = when (val st = cloudSyncState) {
                is CloudSyncUiState.Synced ->
                    "Cloud Synced (${st.sessionCount} sessions)${st.userEmail?.let { " • $it" } ?: ""}"
                is CloudSyncUiState.Syncing -> st.message
                is CloudSyncUiState.OfflinePaused -> "Cloud Sync Paused (${st.userEmail ?: "Offline"})"
                is CloudSyncUiState.Error -> "Sync Issue • Tap to retry"
                CloudSyncUiState.SignedOut -> "Tap to sign in & sync sessions across devices"
            }
            Surface(
                onClick = {
                    coroutineScope.launch {
                        if (cloudSyncState is CloudSyncUiState.SignedOut) {
                            val auth = CloudSyncManager.resolveFirebaseAuthOrNull()
                            if (auth != null) {
                                when (val res = GoogleAuthHelper.signInInteractive(context, auth)) {
                                    is GoogleSignInOutcome.Success -> {
                                        CloudSyncManager.bindAuthenticatedSession(context, repository, res.user)
                                    }
                                    is GoogleSignInOutcome.Error -> {
                                        ListeningStateManager.setStatusMessage(res.message)
                                    }
                                    GoogleSignInOutcome.Cancelled -> Unit
                                }
                            } else {
                                ListeningStateManager.setStatusMessage("Google Sign-In unavailable in this environment.")
                            }
                        } else {
                            CloudSyncManager.syncNow(context)
                        }
                    }
                },
                color = syncTint.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, syncTint.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("dashboard_cloud_sync_pill")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = when (cloudSyncState) {
                                is CloudSyncUiState.Synced -> Icons.Default.CloudDone
                                is CloudSyncUiState.Syncing -> Icons.Default.Sync
                                else -> Icons.Default.CloudOff
                            },
                            contentDescription = "Cross-device cloud sync status",
                            tint = syncTint,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = syncLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (cloudSyncState is CloudSyncUiState.SignedOut) "Sign In" else "Sync Now",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = syncTint,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // App Nickname & Siri/Google-Style Voice Wake Bar with Pulsing Standby Indicator
            val isWakeListeningActive = wakeWordEnabled &&
                (wakeStandbyActive || listeningState == ListeningState.LISTENING)
            val wakeSurfaceColor by animateColorAsState(
                targetValue = when {
                    isWakeListeningActive -> EmeraldSuccess.copy(alpha = 0.13f)
                    wakeWordEnabled -> ElectricCyan.copy(alpha = 0.12f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                label = "wake_surface_color"
            )
            val wakeBorderColor by animateColorAsState(
                targetValue = when {
                    isWakeListeningActive -> EmeraldSuccess.copy(alpha = 0.60f)
                    wakeWordEnabled -> ElectricCyan.copy(alpha = 0.42f)
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
                label = "wake_border_color"
            )
            Surface(
                onClick = onNavigateToSettings,
                color = wakeSurfaceColor,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, wakeBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("dashboard_wake_nickname_pill")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        WakeWordPulseOrb(
                            isListening = isWakeListeningActive,
                            batterySaverActive = batterySaverActive,
                            orbSize = 34.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (wakeWordEnabled) {
                                        if (isWakeListeningActive) {
                                            "Listening for \"$wakeNickname\""
                                        } else {
                                            "Nickname \"$wakeNickname\" • Tap to adjust"
                                        }
                                    } else {
                                        "App Nickname: \"$wakeNickname\" (Tap to configure)"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (isWakeListeningActive) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                WakeWordLiveBadge(
                                    isListening = isWakeListeningActive,
                                    batterySaverActive = batterySaverActive
                                )
                            }
                            if (isWakeListeningActive) {
                                Text(
                                    text = buildString {
                                        append("Say \"$wakeNickname\" anytime • ${preferredVoiceSection.label}")
                                        if (lockScreenAccessEnabled) append(" (Lock Screen)")
                                        if (powerSaverPref || wakePowerPolicy.isPowerSaverThrottled) {
                                            append(" • Power Saver (${wakePowerPolicy.effectiveSensitivity.label})")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.5.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (powerSaverPref || wakePowerPolicy.isPowerSaverThrottled) {
                                Text(
                                    text = "${stringResource(R.string.power_saver_badge_label)}: ${wakePowerPolicy.effectiveSensitivity.label}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = EmeraldSuccess,
                                        fontSize = 10.5.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("dashboard_power_saver_pill")
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    FilledTonalButton(
                        onClick = {
                            if (wakeWordEnabled) {
                                AppPreferencesManager.setWakeWordEnabled(context, false)
                                ListeningStateManager.stopWakeWordStandby(context)
                            } else {
                                if (ListeningStateManager.hasRecordAudioPermission(context)) {
                                    ensureNotificationPermissionPrompted()
                                    AppPreferencesManager.setWakeWordEnabled(context, true)
                                    ListeningStateManager.startWakeWordStandby(context)
                                } else {
                                    val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        perms.add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    wakeMicPermissionLauncher.launch(perms.toTypedArray())
                                }
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (wakeWordEnabled) EmeraldSuccess.copy(alpha = 0.22f) else ElectricCyan.copy(alpha = 0.18f),
                            contentColor = if (wakeWordEnabled) EmeraldSuccess else ElectricCyan
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("dashboard_wake_toggle_button")
                    ) {
                        Text(
                            text = if (wakeWordEnabled) "Wake On" else "Enable Wake",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // User choice of active section for mic / nickname wake (Live Sense vs Answers) + Lock-Screen status
            val selectedWakeSection = if (answerMicActive) VoiceTargetSection.ANSWERS else preferredVoiceSection
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(
                    1.dp,
                    if (answerMicActive || lockScreenAccessEnabled) ElectricCyan.copy(alpha = 0.28f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_voice_section_row")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        FilterChip(
                            selected = selectedWakeSection == VoiceTargetSection.LIVE_SENSE,
                            onClick = {
                                ListeningStateManager.switchActiveVoiceSection(
                                    context = context,
                                    section = VoiceTargetSection.LIVE_SENSE,
                                    startMicNow = answerMicActive || listeningState == ListeningState.LISTENING
                                )
                            },
                            label = { Text(stringResource(R.string.section_live_sense), fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                                selectedLabelColor = ElectricCyan
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_target_live_sense_chip")
                        )
                        FilterChip(
                            selected = selectedWakeSection == VoiceTargetSection.ANSWERS,
                            onClick = {
                                ListeningStateManager.switchActiveVoiceSection(
                                    context = context,
                                    section = VoiceTargetSection.ANSWERS,
                                    startMicNow = answerMicActive || listeningState == ListeningState.LISTENING
                                )
                            },
                            label = { Text(stringResource(R.string.section_answers), fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldSuccess.copy(alpha = 0.2f),
                                selectedLabelColor = EmeraldSuccess
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_target_answers_chip")
                        )
                    }
                    if (lockScreenAccessEnabled || answerMicActive) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = EmeraldSuccess.copy(alpha = 0.14f),
                            modifier = Modifier.testTag("dashboard_lockscreen_status_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LockOpen,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (answerMicActive) "Answers Mic On" else "Lock Ready",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = EmeraldSuccess,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OperatingModeSelectorCard(
                activeMode = operatingMode,
                conversationScope = conversationScope,
                universalConsentGranted = universalConsentGranted,
                classroomConsentGranted = classroomConsentGranted,
                isMicListening = listeningState == ListeningState.LISTENING ||
                    listeningState == ListeningState.PROCESSING ||
                    chatVoiceState is ChatVoiceInputState.Recording,
                onSelectMode = { mode -> ListeningStateManager.selectOperatingMode(context, mode) },
                onSelectConversationScope = { scope -> ListeningStateManager.selectConversationScope(context, scope) },
                onToggleUniversalConsent = { granted -> ListeningStateManager.setUniversalConsentGranted(context, granted) },
                onToggleClassroomConsent = { granted -> ListeningStateManager.setClassroomConsentGranted(context, granted) },
                onOpenClassroomDashboard = onOpenClassroomDashboard
            )

            AnimatedVisibility(
                visible = wakeActivationBanner != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                wakeActivationBanner?.let { banner ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmeraldSuccess.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("wake_activation_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Awakened by \"${banner.nickname}\"",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = EmeraldSuccess,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        modifier = Modifier.testTag("wake_banner_title")
                                    )
                                    Text(
                                        text = buildString {
                                            if (banner.inlineCommand.isNotBlank()) {
                                                append("Answering in ${banner.targetSection.label}: \"${banner.inlineCommand}\"")
                                            } else {
                                                append("DoubtSense is on in ${banner.targetSection.label} and ready for your question.")
                                            }
                                            if (banner.fromLockScreen) {
                                                append(" (Lock Screen)")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 11.5.sp
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { ListeningStateManager.dismissWakeActivationBanner() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("dismiss_wake_banner")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.wake_banner_dismiss_cd),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hero Voice & Waveform Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_visualizer_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val isHeroWakeListening = wakeWordEnabled &&
                        (wakeStandbyActive || listeningState == ListeningState.LISTENING)
                    Text(
                        text = when (listeningState) {
                            ListeningState.LISTENING -> "Listening to Conversation..."
                            ListeningState.PAUSED -> "Listening Paused"
                            ListeningState.PROCESSING -> "Analyzing Context & Doubts..."
                            ListeningState.IDLE -> if (isHeroWakeListening) {
                                "Listening for \"$wakeNickname\"..."
                            } else {
                                "Microphone Idle"
                            }
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = if (listeningState == ListeningState.IDLE && isHeroWakeListening) {
                                EmeraldSuccess
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        ),
                        modifier = Modifier.testTag("hero_listening_headline")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Waveform & Ambient Wake-Word Pulse Animation
                    DashboardHeroWaveform(
                        isListening = listeningState == ListeningState.LISTENING,
                        batterySaverActive = batterySaverActive,
                        isWakeStandby = isHeroWakeListening,
                        wakeNickname = wakeNickname
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Primary Listening Controls
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (listeningState) {
                            ListeningState.IDLE -> {
                                Button(
                                    onClick = {
                                        val grantedNow = ListeningStateManager.hasRecordAudioPermission(context)
                                        hasMicPermission = grantedNow
                                        if (grantedNow) {
                                            ensureNotificationPermissionPrompted()
                                            ListeningStateManager.startListening(context)
                                        } else {
                                            val permissionsToRequest = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            permissionLauncher.launch(permissionsToRequest.toTypedArray())
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = Slate950
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("start_listening_button")
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Start Listening", fontWeight = FontWeight.Bold)
                                }
                            }
                            ListeningState.LISTENING, ListeningState.PROCESSING -> {
                                FilledTonalButton(
                                    onClick = { ListeningStateManager.pauseListening(context) },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("pause_listening_button")
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pause")
                                }

                                Button(
                                    onClick = { ListeningStateManager.stopListening(context) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = RoseError,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("stop_listening_button")
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop")
                                }
                            }
                            ListeningState.PAUSED -> {
                                Button(
                                    onClick = { ListeningStateManager.resumeListening(context) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldSuccess,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("resume_listening_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resume")
                                }

                                OutlinedButton(
                                    onClick = { ListeningStateManager.stopListening(context) },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("stop_paused_listening_button")
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop")
                                }
                            }
                        }
                    }

                    if (!statusMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = statusMessage ?: "",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            }
        }

        // Real-Time Speech Uncertainty Intensity Gauge
        item {
            DashboardUncertaintyGaugeSection(
                isAnalyzing = isAnalyzing,
                isListening = listeningState == ListeningState.LISTENING
            )
        }

        // Live Speech Transcript Box
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_transcript_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = NeonViolet,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Live Speech Transcript & Context Flow",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Surface(
                                onClick = toggleSummaryPanel,
                                color = if (threadDoubts.isNotEmpty()) {
                                    AmberWarning.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (threadDoubts.isNotEmpty()) {
                                        AmberWarning.copy(alpha = 0.48f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                    }
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("thread_summary_toggle_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lightbulb,
                                        contentDescription = stringResource(R.string.cd_toggle_thread_doubts),
                                        tint = if (threadDoubts.isNotEmpty()) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${stringResource(R.string.thread_doubts_button_label)} (${threadDoubts.size})",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (threadDoubts.isNotEmpty()) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }

                        val hasLivePartialText by remember {
                            ListeningStateManager.liveTranscript.map { it.isNotBlank() }.distinctUntilChanged()
                        }.collectAsState(initial = false)
                        val isRecordingAudioForStt = chatVoiceState is ChatVoiceInputState.Recording
                        val isTranscribingAudioForStt = chatVoiceState is ChatVoiceInputState.Transcribing
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isRecordingAudioForStt) {
                                        ListeningStateManager.stopChatVoiceInput()
                                    } else if (!isTranscribingAudioForStt) {
                                        val grantedNow = ListeningStateManager.hasRecordAudioPermission(context)
                                        hasMicPermission = grantedNow
                                        if (grantedNow) {
                                            ListeningStateManager.startDirectAudioRecording(context)
                                        } else {
                                            pendingHandsFreeActivation = false
                                            pendingDirectRecordingActivation = true
                                            chatMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                enabled = !isTranscribingAudioForStt,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRecordingAudioForStt) RoseError else ElectricCyan,
                                    contentColor = if (isRecordingAudioForStt) Color.White else Slate950
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_start_recording_button")
                            ) {
                                Icon(
                                    imageVector = if (isRecordingAudioForStt) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = if (isRecordingAudioForStt) {
                                        stringResource(R.string.cd_stop_recording)
                                    } else {
                                        stringResource(R.string.cd_start_recording)
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isRecordingAudioForStt) {
                                        stringResource(R.string.action_stop_recording)
                                    } else {
                                        stringResource(R.string.action_start_recording)
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = onOpenRealtimeHighlighter,
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("open_realtime_highlighter_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Psychology,
                                    contentDescription = stringResource(R.string.cd_open_realtime_highlighter),
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.realtime_highlight_open_label),
                                    color = ElectricCyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if (conversationHistory.isNotEmpty() || liveChatTurns.isNotEmpty() || threadDoubts.isNotEmpty() || latestDoubt != null || hasStoredDoubts) {
                                OutlinedButton(
                                    onClick = {
                                        summaryCopied = false
                                        showConversationSummaryDialog = true
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("export_session_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = stringResource(R.string.cd_share_export_conversation),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.action_share_export),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (conversationHistory.isNotEmpty() || hasLivePartialText) {
                                OutlinedButton(
                                    onClick = { ListeningStateManager.clearTranscript() },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Clear", fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    // Real-Time In-Chat Visual Notification Strip when a doubt is detected
                    AnimatedVisibility(
                        visible = liveDoubtAlert != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        liveDoubtAlert?.let { alert ->
                            val bannerAccent = if (alert.isAmbiguous) RoseError else AmberWarning
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = bannerAccent.copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("live_doubt_visual_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .fillMaxHeight()
                                            .background(bannerAccent)
                                    )
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lightbulb,
                                            contentDescription = stringResource(R.string.chat_visual_banner_title),
                                            tint = bannerAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (alert.isAmbiguous) {
                                                    "${stringResource(R.string.chat_doubt_ambiguous_badge)} • ${alert.topic}"
                                                } else {
                                                    "${stringResource(R.string.chat_doubt_detected_badge)} • ${alert.topic}"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = bannerAccent,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val bannerSegmentPreview = alert.flaggedSegments.firstOrNull() ?: alert.snippet
                                            Text(
                                                text = if (alert.flaggedSegments.isNotEmpty()) {
                                                    "${stringResource(R.string.chat_flagged_segment_label)}: \"$bannerSegmentPreview\""
                                                } else {
                                                    "\"$bannerSegmentPreview\""
                                                },
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 11.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(
                                            onClick = { ListeningStateManager.selectDoubtById(alert.doubtId, context) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("inspect_live_doubt_banner")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.action_inspect_doubt),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = bannerAccent
                                            )
                                        }
                                        IconButton(
                                            onClick = { ListeningStateManager.dismissLiveDoubtAlert() },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("dismiss_live_doubt_banner")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.cd_dismiss_doubt_banner),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = latestLearningGap != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        latestLearningGap?.let { gap ->
                            LearningGapRecommendationCard(
                                recommendation = gap,
                                isBusy = isAnalyzing,
                                onReviewPrerequisite = {
                                    ListeningStateManager.reviewPrerequisiteConcept(gap, context)
                                },
                                onDismiss = {
                                    ListeningStateManager.dismissLearningGap()
                                },
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = latestAgentDecision != null &&
                            latestAgentDecision?.selectedAction != com.example.ai.AgentAction.NO_ACTION,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        latestAgentDecision?.let { decision ->
                            AgentExplanationCard(
                                decision = decision,
                                helpfulVote = latestInterventionHelpful,
                                onVoteHelpful = { helpful ->
                                    ListeningStateManager.markLatestInterventionHelpful(context, helpful)
                                },
                                onStartUnderstandingCheck = {
                                    ListeningStateManager.startUnderstandingCheckForLatest()
                                },
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = activeUnderstandingPrompt != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        activeUnderstandingPrompt?.let { prompt ->
                            UnderstandingCheckCard(
                                prompt = prompt,
                                evaluation = latestAssessmentEvaluation,
                                onSubmitResponse = { response ->
                                    ListeningStateManager.submitUnderstandingResponse(context, response)
                                },
                                onDismiss = {
                                    ListeningStateManager.dismissUnderstandingCheck()
                                },
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        DashboardTranscriptFeedSection(
                            liveChatTurns = liveChatTurns,
                            conversationHistory = conversationHistory,
                            batterySaverActive = batterySaverActive,
                            onInspectDoubt = { doubtId ->
                                ListeningStateManager.selectDoubtById(doubtId, context)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Three AI-Suggested Clarification Questions for the active detected doubt
                    val activeThreadDoubt = threadDoubts.lastOrNull()
                    val activeClarificationDoubt = activeThreadDoubt?.doubt ?: latestDoubt
                    val activeClarificationQuestions = remember(
                        activeThreadDoubt?.doubt?.id,
                        activeThreadDoubt?.clarificationQuestions,
                        latestDoubt?.id
                    ) {
                        activeThreadDoubt?.clarificationQuestions?.takeIf { it.size == 3 }
                            ?: activeClarificationDoubt?.let { ListeningStateManager.getClarificationQuestionsForDoubt(it) }.orEmpty()
                    }
                    AnimatedVisibility(
                        visible = activeClarificationDoubt != null && activeClarificationQuestions.isNotEmpty(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        activeClarificationDoubt?.let { sourceDoubt ->
                            ClarificationQuestionsPanel(
                                questions = activeClarificationQuestions,
                                topic = sourceDoubt.topic,
                                isBusy = isAnalyzing,
                                onQuestionClick = { question ->
                                    ListeningStateManager.askClarificationQuestionInChat(
                                        question = question,
                                        sourceDoubt = sourceDoubt,
                                        context = context
                                    )
                                },
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                        }
                    }

                    // Inline Microphone Permission Rationale / Settings Banner inside Chat Interface
                    val permissionDeniedState = chatVoiceState as? ChatVoiceInputState.PermissionDenied
                    AnimatedVisibility(
                        visible = permissionDeniedState != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        permissionDeniedState?.let { denied ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = RoseError.copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, RoseError.copy(alpha = 0.38f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .testTag("chat_mic_permission_banner")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MicOff,
                                            contentDescription = null,
                                            tint = RoseError,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.chat_mic_permission_title),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                color = RoseError,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { ListeningStateManager.dismissChatMicBanner() },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("dismiss_chat_mic_permission_banner")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.cd_dismiss_mic_permission),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (denied.permanentlyDenied) {
                                            stringResource(R.string.chat_mic_permission_permanently_denied)
                                        } else {
                                            stringResource(R.string.chat_mic_permission_rationale)
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (denied.permanentlyDenied) {
                                            FilledTonalButton(
                                                onClick = { openAppMicrophoneSettings(context) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("open_app_settings_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Settings,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(stringResource(R.string.action_open_app_settings))
                                            }
                                        } else {
                                            Button(
                                                onClick = {
                                                    chatMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = ElectricCyan,
                                                    contentColor = Slate950
                                                ),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("grant_chat_mic_permission_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Mic,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.action_grant_mic_permission),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Active Real-Time Voice-to-Text Recording Bar inside Chat
                    val activeRecording = chatVoiceState as? ChatVoiceInputState.Recording
                    val isTranscribingVoice = chatVoiceState is ChatVoiceInputState.Transcribing
                    val voiceErrorState = chatVoiceState as? ChatVoiceInputState.Error
                    AnimatedVisibility(
                        visible = activeRecording != null || isTranscribingVoice || voiceErrorState != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeRecording?.let { rec ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ElectricCyan.copy(alpha = 0.11f),
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chat_voice_recording_bar")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(9.dp)
                                                    .clip(CircleShape)
                                                    .background(RoseError)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Recording Voice-to-Text • ${rec.elapsedSeconds}s (${rec.modeLabel})",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        color = ElectricCyan,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                )
                                                Text(
                                                    text = rec.partialTranscript.ifBlank {
                                                        "Speak your question naturally — auto-submits when you pause"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = if (rec.partialTranscript.isNotBlank()) FontWeight.Medium else FontWeight.Normal
                                                    ),
                                                    modifier = Modifier.testTag("chat_voice_live_text")
                                                )
                                            }
                                            IconButton(
                                                onClick = { ListeningStateManager.stopChatVoiceInput() },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(EmeraldSuccess.copy(alpha = 0.18f))
                                                    .testTag("chat_voice_stop_send_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = stringResource(R.string.chat_voice_mic_stop_cd),
                                                    tint = EmeraldSuccess
                                                )
                                            }
                                            IconButton(
                                                onClick = { ListeningStateManager.cancelChatVoiceInput() },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("chat_voice_cancel_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = stringResource(R.string.chat_voice_cancel_cd),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { rec.audioLevel.coerceIn(0.08f, 1f) },
                                            color = ElectricCyan,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }

                            if (isTranscribingVoice) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AmberWarning.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chat_voice_transcribing_indicator")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = AmberWarning
                                        )
                                        Text(
                                            text = stringResource(R.string.chat_voice_transcribing),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = AmberWarning,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                    }
                                }
                            }

                            voiceErrorState?.let { err ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = RoseError.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, RoseError.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chat_voice_error_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = err.message,
                                            style = MaterialTheme.typography.bodySmall.copy(color = RoseError),
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { ListeningStateManager.dismissChatMicBanner() },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.cd_dismiss_mic_permission),
                                                tint = RoseError,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Hands-Free Voice Toggle Strip inside Chat
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = handsFreeVoiceMode,
                            onClick = {
                                if (handsFreeVoiceMode) {
                                    ListeningStateManager.setHandsFreeVoiceMode(false)
                                } else {
                                    val grantedNow = ListeningStateManager.hasRecordAudioPermission(context)
                                    hasMicPermission = grantedNow
                                    if (grantedNow) {
                                        ListeningStateManager.setHandsFreeVoiceMode(true, context)
                                    } else {
                                        pendingHandsFreeActivation = true
                                        chatMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.RecordVoiceOver,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.chat_hands_free_label),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                                selectedLabelColor = ElectricCyan,
                                selectedLeadingIconColor = ElectricCyan
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("chat_hands_free_toggle")
                        )
                        Text(
                            text = if (handsFreeVoiceMode) {
                                stringResource(R.string.chat_hands_free_active_hint)
                            } else if (!hasMicPermission) {
                                "Tap mic to grant audio permission"
                            } else {
                                "Tap mic to speak hands-free"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (handsFreeVoiceMode) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // In-Chat Voice + Text Composer Bar
                    val isRecordingChatVoice = activeRecording != null
                    val composerText = if (isRecordingChatVoice && activeRecording?.partialTranscript?.isNotBlank() == true) {
                        activeRecording.partialTranscript
                    } else {
                        manualInputText
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = composerText,
                            onValueChange = {
                                if (!isRecordingChatVoice) {
                                    manualInputText = it
                                }
                            },
                            readOnly = isRecordingChatVoice,
                            placeholder = { Text(stringResource(R.string.chat_composer_placeholder)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_speech_input"),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (isRecordingChatVoice) {
                                        ListeningStateManager.stopChatVoiceInput()
                                    } else if (manualInputText.isNotBlank()) {
                                        ListeningStateManager.onUtteranceFinalized(
                                            manualInputText,
                                            context,
                                            isExplicitQuery = true
                                        )
                                        manualInputText = ""
                                    }
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = if (isRecordingChatVoice) ElectricCyan else MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = if (isRecordingChatVoice) ElectricCyan.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        )

                        IconButton(
                            onClick = {
                                if (isRecordingChatVoice) {
                                    ListeningStateManager.stopChatVoiceInput()
                                } else {
                                    val grantedNow = ListeningStateManager.hasRecordAudioPermission(context)
                                    hasMicPermission = grantedNow
                                    if (grantedNow) {
                                        ListeningStateManager.startChatVoiceInput(context)
                                    } else {
                                        pendingHandsFreeActivation = false
                                        chatMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            enabled = !isTranscribingVoice,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isRecordingChatVoice) RoseError else NeonViolet.copy(alpha = 0.22f)
                                )
                                .testTag("chat_voice_mic_button")
                        ) {
                            Icon(
                                imageVector = if (isRecordingChatVoice) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = if (isRecordingChatVoice) {
                                    stringResource(R.string.chat_voice_mic_stop_cd)
                                } else {
                                    stringResource(R.string.chat_voice_mic_start_cd)
                                },
                                tint = if (isRecordingChatVoice) Color.White else NeonViolet
                            )
                        }

                        IconButton(
                            onClick = {
                                if (isRecordingChatVoice) {
                                    ListeningStateManager.stopChatVoiceInput()
                                } else if (manualInputText.isNotBlank()) {
                                    ListeningStateManager.onUtteranceFinalized(
                                        manualInputText,
                                        context,
                                        isExplicitQuery = true
                                    )
                                    manualInputText = ""
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ElectricCyan)
                                .testTag("send_manual_speech_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = Slate950
                            )
                        }
                    }
                }
            }
        }

        // Context Test Scenarios (Sample doubts to test without needing real microphone hardware)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_scenarios_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "🧪 Test Contextual Scenarios (Tap to Simulate)",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Verify context-tracking, ambiguity clarification, and notification summaries:",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScenarioChip(
                            label = "🌲 ML Random Forest (Dialogue Context)",
                            utterance = "But how do they actually work together?",
                            onClick = {
                                ListeningStateManager.onUtteranceFinalized("Person A: Random Forest uses multiple decision trees.", context)
                                ListeningStateManager.onUtteranceFinalized("Person B: But how do they actually work together?", context)
                            }
                        )
                        ScenarioChip(
                            label = "🧬 Cellular Biology Doubt",
                            utterance = "I don't understand how ATP synthase actually creates energy from the proton gradient.",
                            onClick = { ListeningStateManager.onUtteranceFinalized(it, context) }
                        )
                        ScenarioChip(
                            label = "⚡ Algorithms / Big-O",
                            utterance = "Why is merge sort O(n log n) in all cases while quicksort can degrade to O(n squared)?",
                            onClick = { ListeningStateManager.onUtteranceFinalized(it, context) }
                        )
                        ScenarioChip(
                            label = "❓ Ambiguous Doubt (Asks for Clarification)",
                            utterance = "Wait, why does that balance change when they react?",
                            onClick = { ListeningStateManager.onUtteranceFinalized(it, context) }
                        )
                        ScenarioChip(
                            label = "☕ Non-Doubt Statement (Ignored)",
                            utterance = "Hey guys, let's grab coffee at 3pm after the lecture.",
                            onClick = { ListeningStateManager.onUtteranceFinalized(it, context) }
                        )
                    }
                }
            }
        }

        // Latest Detected Doubt Card
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "💡 Latest Detected Doubt & Answer",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )

                    OutlinedButton(
                        onClick = onNavigateToHistory,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("view_history_trends_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ShowChart,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = ElectricCyan
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Trends & History", fontSize = 11.sp)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (latestDoubt != null) {
                    DoubtCard(
                        doubt = latestDoubt!!,
                        initialExpandedDetailed = false
                    )
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No doubts detected yet. Start listening or tap a sample scenario above!",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(88.dp))
        }
            } // end LazyColumn

            AnimatedVisibility(visible = showWideSidePanel) {
                ThreadDoubtsSummaryPanel(
                    threadDoubts = threadDoubts,
                    isBusy = isAnalyzing,
                    onInspectDoubt = { entry ->
                        ListeningStateManager.selectDoubtForDetail(entry.doubt)
                    },
                    onAskClarification = { question, sourceDoubt ->
                        ListeningStateManager.askClarificationQuestionInChat(
                            question = question,
                            sourceDoubt = sourceDoubt,
                            context = context
                        )
                    },
                    onClose = {
                        isSummaryManuallyOpen = false
                        sidePanelDismissedByUser = true
                    },
                    onShareSummary = {
                        summaryCopied = false
                        showConversationSummaryDialog = true
                    },
                    modifier = Modifier
                        .width(320.dp)
                        .fillMaxHeight()
                        .padding(top = 12.dp, end = 16.dp, bottom = 12.dp)
                        .testTag("thread_doubts_side_panel")
                )
            }
        } // end Row

        // Compact Floating Summary Trigger Pill (BottomStart to stay clear of BottomEnd Export FAB)
        if (!isWideScreen && !showCompactFloatingPanel && threadDoubts.isNotEmpty()) {
            Surface(
                onClick = { isSummaryManuallyOpen = true },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.55f)),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 16.dp)
                    .heightIn(min = 48.dp)
                    .testTag("thread_doubts_floating_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = stringResource(R.string.cd_toggle_thread_doubts),
                        tint = AmberWarning,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${stringResource(R.string.thread_doubts_button_label)} (${threadDoubts.size})",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }

        // Compact Floating Summary Overlay View
        AnimatedVisibility(
            visible = showCompactFloatingPanel,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            ThreadDoubtsSummaryPanel(
                threadDoubts = threadDoubts,
                isBusy = isAnalyzing,
                onInspectDoubt = { entry ->
                    isSummaryManuallyOpen = false
                    ListeningStateManager.selectDoubtForDetail(entry.doubt)
                },
                onAskClarification = { question, sourceDoubt ->
                    isSummaryManuallyOpen = false
                    ListeningStateManager.askClarificationQuestionInChat(
                        question = question,
                        sourceDoubt = sourceDoubt,
                        context = context
                    )
                },
                onClose = { isSummaryManuallyOpen = false },
                onShareSummary = {
                    isSummaryManuallyOpen = false
                    summaryCopied = false
                    showConversationSummaryDialog = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("thread_doubts_floating_panel")
            )
        }
    } // end BoxWithConstraints

    if (showConversationSummaryDialog) {
        val formattedSummary = remember(
            liveChatTurns,
            threadDoubts,
            conversationHistory,
            latestDoubt,
            summaryStyle,
            showConversationSummaryDialog
        ) {
            ConversationSummaryFormatter.buildCopyableSummary(
                turns = liveChatTurns,
                threadDoubts = threadDoubts,
                fallbackHistory = conversationHistory,
                fallbackLatestDoubt = latestDoubt,
                style = summaryStyle
            )
        }
        Dialog(
            onDismissRequest = { showConversationSummaryDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 720.dp)
                    .testTag("conversation_summary_export_dialog"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.summary_dialog_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                            Text(
                                text = stringResource(R.string.summary_dialog_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            )
                        }
                        IconButton(
                            onClick = { showConversationSummaryDialog = false },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_conversation_summary_dialog")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_close_summary_dialog)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = summaryStyle == ConversationSummaryStyle.CLEAN_TEXT,
                            onClick = {
                                summaryStyle = ConversationSummaryStyle.CLEAN_TEXT
                                summaryCopied = false
                            },
                            label = { Text(stringResource(R.string.summary_format_plain)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("summary_style_clean_chip")
                        )
                        FilterChip(
                            selected = summaryStyle == ConversationSummaryStyle.MARKDOWN,
                            onClick = {
                                summaryStyle = ConversationSummaryStyle.MARKDOWN
                                summaryCopied = false
                            },
                            label = { Text(stringResource(R.string.summary_format_markdown)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("summary_style_markdown_chip")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 140.dp, max = 300.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = formattedSummary,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 18.sp
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                                    .testTag("conversation_summary_preview_text")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val copied = ClipboardHelper.copyAnswer(
                                    context = context,
                                    text = formattedSummary,
                                    label = "DoubtSense Conversation Summary",
                                    showToast = true,
                                    customToastMessage = context.getString(R.string.summary_copied_toast)
                                )
                                if (copied) {
                                    summaryCopied = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (summaryCopied) EmeraldSuccess else ElectricCyan,
                                contentColor = if (summaryCopied) Color.White else Slate950
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("copy_conversation_summary_button")
                        ) {
                            Icon(
                                imageVector = if (summaryCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (summaryCopied) {
                                    stringResource(R.string.action_copied_summary)
                                } else {
                                    stringResource(R.string.action_copy_summary)
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                ShareHelper.sharePlainTextSummary(
                                    context = context,
                                    summaryText = formattedSummary
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("share_conversation_summary_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_share_text),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showConversationSummaryDialog = false
                                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                saveLiveSessionTxtLauncher.launch("doubtsense_live_session_$ts.txt")
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_save_session_txt")
                        ) {
                            Text("Save .txt", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showConversationSummaryDialog = false
                                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                saveLiveSessionPdfLauncher.launch("doubtsense_live_session_$ts.pdf")
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_save_session_pdf")
                        ) {
                            Text("Save .pdf", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showConversationSummaryDialog = false
                                coroutineScope.launch {
                                    val doubts = loadCurrentSessionDoubts()
                                    ShareHelper.exportFullConversation(
                                        context = context,
                                        conversationTurns = conversationHistory,
                                        doubts = doubts,
                                        format = ExportDocumentFormat.PDF,
                                        title = "DoubtSense Live Session & Analysis",
                                        sessions = liveSessionSnapshotList()
                                    )
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_share_session_pdf")
                        ) {
                            Text("Share PDF", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showConversationSummaryDialog = false
                                coroutineScope.launch {
                                    val doubts = loadCurrentSessionDoubts()
                                    ShareHelper.exportFullConversation(
                                        context = context,
                                        conversationTurns = conversationHistory,
                                        doubts = doubts,
                                        format = ExportDocumentFormat.STRUCTURED_TEXT,
                                        title = "DoubtSense Live Session & Analysis",
                                        sessions = liveSessionSnapshotList()
                                    )
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_share_session_txt")
                        ) {
                            Text("Share .txt", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    selectedDoubtForDetail?.let { inspectedDoubt ->
        val inspectedClarifications = remember(inspectedDoubt.id, threadDoubts) {
            ListeningStateManager.getClarificationQuestionsForDoubt(inspectedDoubt)
        }
        Dialog(
            onDismissRequest = { ListeningStateManager.selectDoubtForDetail(null) },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 700.dp)
                    .testTag("live_doubt_inspect_dialog"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Highlighted Doubt Details",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        IconButton(
                            onClick = { ListeningStateManager.selectDoubtForDetail(null) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_live_doubt_inspect_dialog")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close highlighted doubt details")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DoubtCard(
                            doubt = inspectedDoubt,
                            initialExpandedDetailed = true
                        )
                        if (inspectedClarifications.isNotEmpty()) {
                            ClarificationQuestionsPanel(
                                questions = inspectedClarifications,
                                topic = inspectedDoubt.topic,
                                isBusy = isAnalyzing,
                                tagPrefix = "inspect_clarification",
                                onQuestionClick = { question ->
                                    ListeningStateManager.selectDoubtForDetail(null)
                                    ListeningStateManager.askClarificationQuestionInChat(
                                        question = question,
                                        sourceDoubt = inspectedDoubt,
                                        context = context
                                    )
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
private fun ChatTranscriptTurnRow(
    turn: LiveChatTurn,
    batterySaverActive: Boolean,
    onInspectDoubt: (Long) -> Unit
) {
    val isHighlightedDoubt = turn.highlightState == ChatTurnHighlightState.DOUBT_CONFIRMED ||
        turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT
    val isScanning = turn.highlightState == ChatTurnHighlightState.UNCERTAIN_LIVE

    if (!isHighlightedDoubt && !isScanning) {
        Text(
            text = "• ${turn.text}",
            style = MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.SansSerif
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .testTag("chat_turn_row_${turn.id}")
        )
        return
    }

    val accent = when (turn.highlightState) {
        ChatTurnHighlightState.AMBIGUOUS_DOUBT -> RoseError
        ChatTurnHighlightState.DOUBT_CONFIRMED -> AmberWarning
        ChatTurnHighlightState.UNCERTAIN_LIVE -> ElectricCyan
        ChatTurnHighlightState.NEUTRAL -> MaterialTheme.colorScheme.outline
    }
    val bgAlpha = if (isHighlightedDoubt) 0.11f else 0.07f
    val borderAlpha = if (isHighlightedDoubt) 0.34f else 0.24f

    val pulseAlpha = if (isHighlightedDoubt && !batterySaverActive) {
        val transition = rememberInfiniteTransition(label = "doubt_dot_pulse_${turn.id}")
        val animated by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
        animated
    } else {
        1f
    }

    val badgeLabel = when (turn.highlightState) {
        ChatTurnHighlightState.AMBIGUOUS_DOUBT -> stringResource(R.string.chat_doubt_ambiguous_badge)
        ChatTurnHighlightState.DOUBT_CONFIRMED -> stringResource(R.string.chat_doubt_detected_badge)
        ChatTurnHighlightState.UNCERTAIN_LIVE -> stringResource(R.string.chat_doubt_scanning_badge)
        ChatTurnHighlightState.NEUTRAL -> ""
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = bgAlpha),
        border = BorderStroke(1.dp, accent.copy(alpha = borderAlpha)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (turn.doubtId != null) {
                    Modifier.clickable { onInspectDoubt(turn.doubtId) }
                } else {
                    Modifier
                }
            )
            .semantics(mergeDescendants = true) {}
            .testTag("chat_turn_row_${turn.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = buildString {
                            append(badgeLabel)
                            val topicHint = turn.doubtTopic?.takeIf { it.isNotBlank() }
                            if (topicHint != null) append(" • $topicHint")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("chat_turn_doubt_badge_${turn.id}")
                    )
                }
                val segmentsToHighlight = remember(turn.text, turn.flaggedSegments, isHighlightedDoubt, isScanning) {
                    if (turn.flaggedSegments.isNotEmpty()) {
                        turn.flaggedSegments
                    } else if (isHighlightedDoubt || isScanning) {
                        DoubtSegmentHighlighter.detectLivePartialSegments(turn.text)
                    } else {
                        emptyList()
                    }
                }
                val highlightedTurnText = remember(turn.text, segmentsToHighlight, accent) {
                    if (segmentsToHighlight.isNotEmpty()) {
                        DoubtSegmentHighlighter.buildHighlightedDoubtAnnotatedString(
                            text = turn.text,
                            flaggedSegments = segmentsToHighlight,
                            highlightBackground = accent.copy(alpha = 0.28f),
                            highlightForeground = accent
                        )
                    } else {
                        null
                    }
                }
                if (highlightedTurnText != null) {
                    Text(
                        text = highlightedTurnText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isHighlightedDoubt) FontWeight.Medium else FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif
                        )
                    )
                } else {
                    Text(
                        text = turn.text,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isHighlightedDoubt) FontWeight.Medium else FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif
                        )
                    )
                }

                if (isHighlightedDoubt && turn.flaggedSegments.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {}
                            .testTag("chat_turn_flagged_segments_${turn.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.chat_flagged_segment_label),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                )
                            )
                            Text(
                                text = turn.flaggedSegments.joinToString(" • ") { "\"$it\"" },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_turn_flagged_segment_text_${turn.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    listeningState: ListeningState,
    isAnalyzing: Boolean
) {
    val (color, text) = when {
        isAnalyzing -> AmberWarning to "Analyzing"
        listeningState == ListeningState.LISTENING -> EmeraldSuccess to "Live Mic"
        listeningState == ListeningState.PAUSED -> AmberWarning to "Paused"
        else -> MaterialTheme.colorScheme.outline to "Idle"
    }

    Surface(
        color = color.copy(alpha = 0.2f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isAnalyzing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 2.dp,
                    color = color
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = color
                )
            )
        }
    }
}

@Composable
private fun ScenarioChip(
    label: String,
    utterance: String,
    onClick: (String) -> Unit
) {
    FilledTonalButton(
        onClick = { onClick(utterance) },
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DashboardHeroWaveform(
    isListening: Boolean,
    batterySaverActive: Boolean,
    isWakeStandby: Boolean,
    wakeNickname: String
) {
    val audioRms by ListeningStateManager.audioRms.collectAsState()
    WaveformVisualizer(
        isListening = isListening,
        audioRms = audioRms,
        batterySaverActive = batterySaverActive,
        isWakeStandby = isWakeStandby,
        wakeNickname = wakeNickname
    )
}

@Composable
private fun DashboardUncertaintyGaugeSection(
    isAnalyzing: Boolean,
    isListening: Boolean
) {
    val uncertaintyIntensity by ListeningStateManager.uncertaintyIntensity.collectAsState()
    val uncertaintyLabel by ListeningStateManager.uncertaintyLabel.collectAsState()
    UncertaintyGauge(
        uncertaintyIntensity = uncertaintyIntensity,
        uncertaintyLabel = uncertaintyLabel,
        isAnalyzing = isAnalyzing,
        isListening = isListening
    )
}

@Composable
private fun DashboardTranscriptFeedSection(
    liveChatTurns: List<LiveChatTurn>,
    conversationHistory: List<String>,
    batterySaverActive: Boolean,
    onInspectDoubt: (Long) -> Unit
) {
    val liveTranscript by ListeningStateManager.liveTranscript.collectAsState()
    val liveTranscriptHighlight by ListeningStateManager.liveTranscriptHighlight.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (liveChatTurns.isEmpty() && conversationHistory.isEmpty() && liveTranscript.isBlank()) {
            Text(
                text = "Start speaking or tap a sample conversation below to see real-time doubt recognition in action...",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            )
        } else {
            if (liveChatTurns.isNotEmpty()) {
                liveChatTurns.takeLast(6).forEach { turn ->
                    ChatTranscriptTurnRow(
                        turn = turn,
                        batterySaverActive = batterySaverActive,
                        onInspectDoubt = onInspectDoubt
                    )
                }
            } else {
                conversationHistory.takeLast(4).forEach { turn ->
                    Text(
                        text = "• $turn",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.SansSerif
                        ),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }

            if (liveTranscript.isNotBlank()) {
                val isLiveDoubt = liveTranscriptHighlight == ChatTurnHighlightState.UNCERTAIN_LIVE
                val partialSegments = remember(liveTranscript) {
                    DoubtSegmentHighlighter.detectLivePartialSegments(liveTranscript)
                }
                val liveBg by animateColorAsState(
                    targetValue = if (isLiveDoubt) AmberWarning.copy(alpha = 0.13f) else ElectricCyan.copy(alpha = 0.08f),
                    animationSpec = tween(250),
                    label = "live_transcript_bg"
                )
                val liveBorder by animateColorAsState(
                    targetValue = if (isLiveDoubt) AmberWarning.copy(alpha = 0.40f) else ElectricCyan.copy(alpha = 0.25f),
                    animationSpec = tween(250),
                    label = "live_transcript_border"
                )
                val liveTint = if (isLiveDoubt) AmberWarning else ElectricCyan
                val liveAnnotated = remember(liveTranscript, partialSegments, isLiveDoubt) {
                    if (isLiveDoubt && partialSegments.isNotEmpty()) {
                        DoubtSegmentHighlighter.buildHighlightedDoubtAnnotatedString(
                            text = "🎙️ $liveTranscript...",
                            flaggedSegments = partialSegments,
                            highlightBackground = AmberWarning.copy(alpha = 0.28f),
                            highlightForeground = AmberWarning
                        )
                    } else {
                        null
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = liveBg,
                    border = BorderStroke(1.dp, liveBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .testTag("live_partial_transcript_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(liveTint)
                        )
                        if (liveAnnotated != null) {
                            Text(
                                text = liveAnnotated,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Text(
                                text = "🎙️ $liveTranscript...",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = liveTint,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (isLiveDoubt) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AmberWarning.copy(alpha = 0.18f),
                                modifier = Modifier.testTag("live_partial_doubt_indicator")
                            ) {
                                Text(
                                    text = stringResource(R.string.chat_live_doubt_signal),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = AmberWarning,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun findHostActivity(context: Context): Activity? = when (context) {
    is Activity -> context
    is ContextWrapper -> findHostActivity(context.baseContext)
    else -> null
}

private fun openAppMicrophoneSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
