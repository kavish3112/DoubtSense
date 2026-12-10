package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AnswerEngineResult
import com.example.data.remote.CloudSyncManager
import com.example.data.remote.GoogleAuthHelper
import com.example.service.ListeningStateManager
import com.example.service.VoiceRouteTarget
import com.example.ui.screens.AnswerEngineScreen
import com.example.ui.screens.CategoryDashboardScreen
import com.example.ui.screens.ClassroomDashboardScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.RealtimeDoubtHighlightScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.Slate950
import com.example.util.AppPreferencesManager
import com.example.util.DocumentExportHelper
import com.example.util.ExportDocumentFormat
import com.example.util.ShareHelper
import com.example.util.VoiceTargetSection
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.model.DoubtItem
import com.example.util.TtsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppDestination(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CONVERSATION("Live Sense", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_dashboard"),
    ANSWER_ENGINE("Answer", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_answer_engine"),
    CATEGORY_DASHBOARD("Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_category_dashboard"),
    HISTORY("Logs", Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

@Composable
fun DoubtSenseApp(
    targetDoubtId: Long? = null,
    openHistoryTrigger: Int = 0,
    initialDestination: AppDestination? = null,
    shortcutTrigger: Int = 0,
    autoStartVoiceTrigger: Int = 0,
    wakeWordTrigger: Int = 0,
    wakeTargetDestination: AppDestination? = null,
    displayLockedAnswerDoubtId: Long? = null,
    displayLockedAnswerTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var currentDestination by remember { mutableStateOf(initialDestination ?: AppDestination.CONVERSATION) }
    var focusedDoubtId by remember { mutableStateOf(targetDoubtId) }
    var selectedCategoryFilter by remember { mutableStateOf<String?>(null) }
    var selectedTagFilter by remember { mutableStateOf<String?>(null) }
    var showFabExportMenu by remember { mutableStateOf(false) }
    var showRealtimeHighlighter by remember { mutableStateOf(false) }
    var showClassroomDashboard by remember { mutableStateOf(false) }
    var revisitedAnswerResult by remember { mutableStateOf<AnswerEngineResult?>(null) }
    var revisitTrigger by remember { mutableIntStateOf(0) }
    var lockedAnswerModalDoubt by remember { mutableStateOf<DoubtItem?>(null) }

    val pendingNavRequest by ListeningStateManager.pendingNavigationRequest.collectAsState()
    val repository = remember { ListeningStateManager.getRepository(context) }
    val autoCloudSyncEnabled by AppPreferencesManager.autoCloudSyncEnabled.collectAsState()
    val offlineMode by AppPreferencesManager.offlineMode.collectAsState()
    val firebaseAuth = remember { CloudSyncManager.resolveFirebaseAuthOrNull() }
    val authStateFlow = remember(firebaseAuth) {
        firebaseAuth?.let { GoogleAuthHelper.authStateFlow(it) } ?: flowOf(null)
    }
    val observedUser by authStateFlow.collectAsStateWithLifecycle(initialValue = firebaseAuth?.currentUser)
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        AppPreferencesManager.ensureInitialized(context)
        if (firebaseAuth != null && firebaseAuth.currentUser == null && autoCloudSyncEnabled && !offlineMode) {
            runCatching { GoogleAuthHelper.attemptAutoSignIn(context, firebaseAuth) }
        }
    }

    LaunchedEffect(observedUser?.uid, autoCloudSyncEnabled, offlineMode) {
        CloudSyncManager.bindAuthenticatedSession(
            context = context,
            repo = repository,
            user = observedUser,
            autoSyncEnabled = autoCloudSyncEnabled,
            offlineMode = offlineMode
        )
    }

    suspend fun loadCurrentLiveSessionDoubts(): List<com.example.data.model.DoubtItem> = withContext(Dispatchers.IO) {
        val latest = ListeningStateManager.latestDetectedDoubt.value
        val stored = repository.getAllDoubtsOnce()
        if (latest != null) {
            listOf(latest) + stored.filter { it.id != latest.id }.take(4)
        } else {
            stored.take(5)
        }
    }

    fun currentLiveSessionSnapshot() = listOfNotNull(ListeningStateManager.getLiveSessionAnalysisSnapshot())

    val saveFabSessionTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { targetUri ->
        if (targetUri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                DocumentExportHelper.writeExportToUri(
                    context = context,
                    targetUri = targetUri,
                    conversationTurns = ListeningStateManager.conversationHistory.value,
                    doubts = loadCurrentLiveSessionDoubts(),
                    format = ExportDocumentFormat.STRUCTURED_TEXT,
                    documentTitle = "DoubtSense Live Session & Analysis",
                    sessions = currentLiveSessionSnapshot()
                )
            }
        }
    }

    val saveFabSessionPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { targetUri ->
        if (targetUri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                DocumentExportHelper.writeExportToUri(
                    context = context,
                    targetUri = targetUri,
                    conversationTurns = ListeningStateManager.conversationHistory.value,
                    doubts = loadCurrentLiveSessionDoubts(),
                    format = ExportDocumentFormat.PDF,
                    documentTitle = "DoubtSense Live Session & Analysis",
                    sessions = currentLiveSessionSnapshot()
                )
            }
        }
    }

    LaunchedEffect(targetDoubtId) {
        if (targetDoubtId != null && targetDoubtId > 0) {
            focusedDoubtId = targetDoubtId
            currentDestination = AppDestination.HISTORY
        }
    }

    LaunchedEffect(openHistoryTrigger) {
        if (openHistoryTrigger > 0) {
            focusedDoubtId = null
            selectedCategoryFilter = null
            currentDestination = AppDestination.HISTORY
        }
    }

    LaunchedEffect(shortcutTrigger, initialDestination) {
        if (shortcutTrigger > 0 && initialDestination != null) {
            focusedDoubtId = null
            selectedCategoryFilter = null
            currentDestination = initialDestination
        }
    }

    LaunchedEffect(wakeWordTrigger, wakeTargetDestination) {
        if (wakeWordTrigger > 0) {
            focusedDoubtId = null
            selectedCategoryFilter = null
            currentDestination = wakeTargetDestination ?: if (
                AppPreferencesManager.preferredVoiceSection.value == VoiceTargetSection.ANSWERS
            ) {
                AppDestination.ANSWER_ENGINE
            } else {
                AppDestination.CONVERSATION
            }
        }
    }

    LaunchedEffect(pendingNavRequest?.id) {
        val req = pendingNavRequest ?: return@LaunchedEffect
        focusedDoubtId = null
        selectedCategoryFilter = null
        currentDestination = when (req.target) {
            VoiceRouteTarget.LIVE_SENSE -> AppDestination.CONVERSATION
            VoiceRouteTarget.ANSWERS -> AppDestination.ANSWER_ENGINE
            VoiceRouteTarget.HISTORY -> AppDestination.HISTORY
            VoiceRouteTarget.SETTINGS -> AppDestination.SETTINGS
        }
        ListeningStateManager.consumePendingNavigation(req.id)
    }

    LaunchedEffect(displayLockedAnswerTrigger, displayLockedAnswerDoubtId) {
        val id = displayLockedAnswerDoubtId
        if (displayLockedAnswerTrigger > 0 && id != null && id > 0L) {
            val loaded = withContext(Dispatchers.IO) {
                repository.getDoubtById(id)
            } ?: ListeningStateManager.latestDetectedDoubt.value?.takeIf { it.id == id }
            if (loaded != null) {
                focusedDoubtId = id
                currentDestination = AppDestination.HISTORY
                lockedAnswerModalDoubt = loaded
            }
        }
    }

    // BackHandler to exit Classroom Dashboard, Real-Time Doubt Highlighter, or return to Live Sense conversation view
    if (showClassroomDashboard && currentDestination == AppDestination.CONVERSATION) {
        BackHandler {
            showClassroomDashboard = false
        }
    } else if (showRealtimeHighlighter && currentDestination == AppDestination.CONVERSATION) {
        BackHandler {
            showRealtimeHighlighter = false
        }
    } else if (currentDestination != AppDestination.CONVERSATION) {
        BackHandler {
            currentDestination = AppDestination.CONVERSATION
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        floatingActionButton = {
            if (currentDestination == AppDestination.CONVERSATION && !showRealtimeHighlighter && !showClassroomDashboard) {
                Box {
                    ExtendedFloatingActionButton(
                        onClick = { showFabExportMenu = true },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.FileDownload,
                                contentDescription = "Export Current Session"
                            )
                        },
                        text = {
                            Text(
                                text = "Export Session",
                                fontWeight = FontWeight.Bold
                            )
                        },
                        containerColor = ElectricCyan,
                        contentColor = Slate950,
                        modifier = Modifier.testTag("export_session_fab")
                    )

                    DropdownMenu(
                        expanded = showFabExportMenu,
                        onDismissRequest = { showFabExportMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("💾 Save Session as Text (.txt)") },
                            onClick = {
                                showFabExportMenu = false
                                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                saveFabSessionTxtLauncher.launch("doubtsense_live_session_$ts.txt")
                            },
                            modifier = Modifier.testTag("fab_save_session_txt")
                        )
                        DropdownMenuItem(
                            text = { Text("💾 Save Session as PDF (.pdf)") },
                            onClick = {
                                showFabExportMenu = false
                                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                saveFabSessionPdfLauncher.launch("doubtsense_live_session_$ts.pdf")
                            },
                            modifier = Modifier.testTag("fab_save_session_pdf")
                        )
                        DropdownMenuItem(
                            text = { Text("📄 Export Session as PDF") },
                            onClick = {
                                showFabExportMenu = false
                                coroutineScope.launch {
                                    val sessionDoubts = loadCurrentLiveSessionDoubts()
                                    ShareHelper.exportFullConversation(
                                        context = context,
                                        conversationTurns = ListeningStateManager.conversationHistory.value,
                                        doubts = sessionDoubts,
                                        format = ExportDocumentFormat.PDF,
                                        title = "DoubtSense Live Session & Analysis",
                                        sessions = currentLiveSessionSnapshot()
                                    )
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("🖨️ Print / Save Printable PDF") },
                            onClick = {
                                showFabExportMenu = false
                                coroutineScope.launch {
                                    val sessionDoubts = loadCurrentLiveSessionDoubts()
                                    DocumentExportHelper.printPdfDocument(
                                        context = context,
                                        conversationTurns = ListeningStateManager.conversationHistory.value,
                                        doubts = sessionDoubts,
                                        documentTitle = "DoubtSense Live Session & Analysis",
                                        sessions = currentLiveSessionSnapshot()
                                    )
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📊 Export Session as CSV (.csv)") },
                            onClick = {
                                showFabExportMenu = false
                                coroutineScope.launch {
                                    val sessionDoubts = loadCurrentLiveSessionDoubts()
                                    ShareHelper.exportFullConversation(
                                        context = context,
                                        conversationTurns = ListeningStateManager.conversationHistory.value,
                                        doubts = sessionDoubts,
                                        format = ExportDocumentFormat.CSV,
                                        title = "DoubtSense Live Session Digest",
                                        sessions = currentLiveSessionSnapshot()
                                    )
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📝 Export as Structured Text (.txt)") },
                            onClick = {
                                showFabExportMenu = false
                                coroutineScope.launch {
                                    val sessionDoubts = loadCurrentLiveSessionDoubts()
                                    ShareHelper.exportFullConversation(
                                        context = context,
                                        conversationTurns = ListeningStateManager.conversationHistory.value,
                                        doubts = sessionDoubts,
                                        format = ExportDocumentFormat.STRUCTURED_TEXT,
                                        title = "DoubtSense Live Session & Analysis",
                                        sessions = currentLiveSessionSnapshot()
                                    )
                                }
                            }
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("bottom_nav_bar")
            ) {
                AppDestination.entries.forEach { destination ->
                    val isSelected = currentDestination == destination
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            showRealtimeHighlighter = false
                            showClassroomDashboard = false
                            if (destination != AppDestination.HISTORY) {
                                selectedCategoryFilter = null
                                selectedTagFilter = null
                            }
                            currentDestination = destination
                        },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) destination.selectedIcon else destination.unselectedIcon,
                                contentDescription = destination.title
                            )
                        },
                        label = {
                            Text(
                                text = destination.title,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag(destination.testTag)
                    )
                }
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Crossfade(
            targetState = currentDestination,
            label = "screen_crossfade",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { destination ->
            when (destination) {
                AppDestination.CONVERSATION -> {
                    when {
                        showClassroomDashboard -> {
                            ClassroomDashboardScreen(
                                onBack = { showClassroomDashboard = false }
                            )
                        }
                        showRealtimeHighlighter -> {
                            RealtimeDoubtHighlightScreen(
                                onBack = { showRealtimeHighlighter = false }
                            )
                        }
                        else -> {
                            DashboardScreen(
                                onNavigateToHistory = {
                                    currentDestination = AppDestination.HISTORY
                                },
                                onNavigateToSettings = {
                                    currentDestination = AppDestination.SETTINGS
                                },
                                onOpenRealtimeHighlighter = {
                                    showRealtimeHighlighter = true
                                },
                                onOpenClassroomDashboard = {
                                    showClassroomDashboard = true
                                }
                            )
                        }
                    }
                }
                AppDestination.ANSWER_ENGINE -> {
                    AnswerEngineScreen(
                        autoStartVoiceTrigger = autoStartVoiceTrigger,
                        revisitedResult = revisitedAnswerResult,
                        revisitTrigger = revisitTrigger
                    )
                }
                AppDestination.CATEGORY_DASHBOARD -> {
                    CategoryDashboardScreen(
                        onSelectCategory = { categoryName ->
                            focusedDoubtId = null
                            selectedTagFilter = null
                            selectedCategoryFilter = categoryName
                            currentDestination = AppDestination.HISTORY
                        },
                        onSelectTag = { tagName ->
                            focusedDoubtId = null
                            selectedCategoryFilter = null
                            selectedTagFilter = tagName
                            currentDestination = AppDestination.HISTORY
                        },
                        onInspectDoubt = { doubtId ->
                            selectedCategoryFilter = null
                            selectedTagFilter = null
                            focusedDoubtId = doubtId
                            currentDestination = AppDestination.HISTORY
                        },
                        onNavigateToLiveSense = {
                            currentDestination = AppDestination.CONVERSATION
                        }
                    )
                }
                AppDestination.HISTORY -> {
                    HistoryScreen(
                        targetDoubtId = focusedDoubtId,
                        initialCategoryFilter = selectedCategoryFilter,
                        onClearInitialCategory = { selectedCategoryFilter = null },
                        initialTagFilter = selectedTagFilter,
                        onClearInitialTag = { selectedTagFilter = null },
                        onRevisitDoubtInAnswerEngine = { doubt ->
                            revisitedAnswerResult = AnswerEngineResult.fromDoubtItem(doubt)
                            revisitTrigger++
                            currentDestination = AppDestination.ANSWER_ENGINE
                        },
                        onContinueSessionInChat = { session ->
                            coroutineScope.launch {
                                val linkedDoubts = withContext(Dispatchers.IO) {
                                    repository.getDoubtsForSessionOnce(session.id)
                                }
                                ListeningStateManager.restoreSessionIntoLiveChat(session, linkedDoubts)
                                currentDestination = AppDestination.CONVERSATION
                            }
                        }
                    )
                }
                AppDestination.SETTINGS -> {
                    SettingsScreen()
                }
            }
        }
    }

    lockedAnswerModalDoubt?.let { doubt ->
        val isSpeakingThisDoubt by TtsManager.isSpeaking.collectAsState()
        val speakingDoubtId by TtsManager.currentlySpeakingDoubtId.collectAsState()
        val isPlaying = isSpeakingThisDoubt && speakingDoubtId == doubt.id

        AlertDialog(
            onDismissRequest = { lockedAnswerModalDoubt = null },
            modifier = Modifier.testTag("locked_screen_answer_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Default.LockOpen,
                    contentDescription = stringResource(R.string.lock_answer_badge),
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "${stringResource(R.string.lock_answer_badge)} • ${doubt.subject}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = doubt.topic,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.lock_answer_sensed_doubt_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "\"${doubt.doubtSnippet}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.lock_answer_quick_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = doubt.quickAnswer,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (doubt.detailedAnswer.isNotBlank() && doubt.detailedAnswer != doubt.quickAnswer) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.lock_answer_detailed_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = doubt.detailedAnswer,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isPlaying) {
                            TtsManager.stop()
                        } else {
                            TtsManager.speakAnswer(
                                context = context,
                                text = "${doubt.topic}. ${doubt.quickAnswer}",
                                doubtId = doubt.id,
                                forceRestart = true
                            )
                        }
                    },
                    modifier = Modifier
                        .sizeIn(minHeight = 48.dp)
                        .testTag("locked_answer_read_aloud_button")
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isPlaying) {
                                stringResource(R.string.lock_answer_stop_audio_button)
                            } else {
                                stringResource(R.string.lock_answer_read_aloud_button)
                            }
                        )
                        Text(
                            text = if (isPlaying) {
                                stringResource(R.string.lock_answer_stop_audio_button)
                            } else {
                                stringResource(R.string.lock_answer_read_aloud_button)
                            }
                        )
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { lockedAnswerModalDoubt = null },
                    modifier = Modifier
                        .sizeIn(minHeight = 48.dp)
                        .testTag("locked_answer_close_button")
                ) {
                    Text(stringResource(R.string.lock_answer_close_button))
                }
            }
        )
    }
}
