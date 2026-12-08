package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.core.app.ActivityCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.DoubtItem
import com.example.service.ChatTurnHighlightState
import com.example.service.ChatVoiceInputState
import com.example.service.ListeningState
import com.example.service.ListeningStateManager
import com.example.service.LiveChatTurn
import com.example.ui.components.ClarificationQuestionsPanel
import com.example.ui.components.DoubtCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.RoseError
import com.example.ui.theme.Slate950
import com.example.util.DoubtSegmentHighlighter
import com.example.util.MarkerCategory
import com.example.util.ProcessedTextAnalysis
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class HighlightFilterMode(val testTagSuffix: String) {
    ALL("all"),
    DOUBTS("doubts"),
    MARKERS("markers"),
    NEUTRAL("neutral")
}

data class RealtimeHighlightUiState(
    val livePartialText: String = "",
    val livePartialHighlight: ChatTurnHighlightState = ChatTurnHighlightState.NEUTRAL,
    val uncertaintyIntensity: Float = 0.05f,
    val uncertaintyLabel: String = "Calm / Neutral",
    val isAnalyzing: Boolean = false,
    val listeningState: ListeningState = ListeningState.IDLE,
    val turns: List<LiveChatTurn> = emptyList(),
    val selectedDoubtForDetail: DoubtItem? = null,
    val chatVoiceState: ChatVoiceInputState = ChatVoiceInputState.Idle
)

@Composable
fun RealtimeDoubtHighlightScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val livePartialText by ListeningStateManager.liveTranscript.collectAsState()
    val livePartialHighlight by ListeningStateManager.liveTranscriptHighlight.collectAsState()
    val uncertaintyIntensity by ListeningStateManager.uncertaintyIntensity.collectAsState()
    val uncertaintyLabel by ListeningStateManager.uncertaintyLabel.collectAsState()
    val isAnalyzing by ListeningStateManager.isAnalyzing.collectAsState()
    val listeningState by ListeningStateManager.listeningState.collectAsState()
    val liveChatTurns by ListeningStateManager.liveChatTurns.collectAsState()
    val selectedDoubtForDetail by ListeningStateManager.selectedDoubtForDetail.collectAsState()
    val chatVoiceState by ListeningStateManager.chatVoiceInputState.collectAsState()

    var draftInput by remember { mutableStateOf("") }
    var pendingDirectRecording by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldStart = pendingDirectRecording
        pendingDirectRecording = false
        if (granted) {
            ListeningStateManager.refreshChatMicPermissionState(context)
            if (shouldStart) {
                ListeningStateManager.startDirectAudioRecording(context)
            }
        } else {
            val showRationale = findHighlightHostActivity(context)?.let {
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

    val uiState = remember(
        livePartialText,
        livePartialHighlight,
        uncertaintyIntensity,
        uncertaintyLabel,
        isAnalyzing,
        listeningState,
        liveChatTurns,
        selectedDoubtForDetail,
        chatVoiceState
    ) {
        RealtimeHighlightUiState(
            livePartialText = livePartialText,
            livePartialHighlight = livePartialHighlight,
            uncertaintyIntensity = uncertaintyIntensity,
            uncertaintyLabel = uncertaintyLabel,
            isAnalyzing = isAnalyzing,
            listeningState = listeningState,
            turns = liveChatTurns,
            selectedDoubtForDetail = selectedDoubtForDetail,
            chatVoiceState = chatVoiceState
        )
    }

    RealtimeDoubtHighlightContent(
        uiState = uiState,
        draftInput = draftInput,
        onDraftChange = { next ->
            draftInput = next
            ListeningStateManager.updateLiveTranscript(next)
        },
        onSubmitDraft = { textToAnalyze ->
            if (textToAnalyze.isNotBlank()) {
                ListeningStateManager.onUtteranceFinalized(
                    utterance = textToAnalyze.trim(),
                    context = context,
                    isExplicitQuery = true
                )
                draftInput = ""
            }
        },
        onInspectDoubt = { doubtId ->
            ListeningStateManager.selectDoubtById(doubtId, context)
        },
        onDismissDoubtDetail = {
            ListeningStateManager.selectDoubtForDetail(null)
        },
        onAskClarification = { question, doubt ->
            ListeningStateManager.selectDoubtForDetail(null)
            ListeningStateManager.askClarificationQuestionInChat(
                question = question,
                sourceDoubt = doubt,
                context = context
            )
        },
        onClearStream = {
            draftInput = ""
            ListeningStateManager.clearTranscript()
        },
        onStartRecording = {
            if (ListeningStateManager.hasRecordAudioPermission(context)) {
                ListeningStateManager.startDirectAudioRecording(context)
            } else {
                pendingDirectRecording = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onStopRecording = {
            ListeningStateManager.stopChatVoiceInput()
        },
        onCancelRecording = {
            ListeningStateManager.cancelChatVoiceInput()
        },
        onRequestMicPermission = {
            pendingDirectRecording = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onOpenAppSettings = {
            openHighlightAppSettings(context)
        },
        onDismissVoiceBanner = {
            ListeningStateManager.dismissChatMicBanner()
        },
        onBack = onBack,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RealtimeDoubtHighlightContent(
    uiState: RealtimeHighlightUiState,
    draftInput: String,
    onDraftChange: (String) -> Unit,
    onSubmitDraft: (String) -> Unit,
    onInspectDoubt: (Long) -> Unit,
    onDismissDoubtDetail: () -> Unit = {},
    onAskClarification: (String, DoubtItem) -> Unit = { _, _ -> },
    onClearStream: () -> Unit = {},
    onStartRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onCancelRecording: () -> Unit = {},
    onRequestMicPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onDismissVoiceBanner: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(HighlightFilterMode.ALL) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val partialAnalysis = remember(uiState.livePartialText, uiState.livePartialHighlight) {
        DoubtSegmentHighlighter.analyzeProcessedText(
            text = uiState.livePartialText,
            isAmbiguous = uiState.livePartialHighlight == ChatTurnHighlightState.AMBIGUOUS_DOUBT
        )
    }

    val analyzedTurns = remember(uiState.turns) {
        uiState.turns.map { turn ->
            val analysis = DoubtSegmentHighlighter.analyzeProcessedText(
                text = turn.text,
                aiSegments = turn.flaggedSegments,
                isAmbiguous = turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT
            )
            turn to analysis
        }
    }

    val doubtTurnsCount = remember(analyzedTurns) {
        analyzedTurns.count { (turn, _) ->
            turn.highlightState == ChatTurnHighlightState.DOUBT_CONFIRMED ||
                turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT
        }
    }
    val markerTurnsCount = remember(analyzedTurns) {
        analyzedTurns.count { (turn, analysis) ->
            turn.highlightState == ChatTurnHighlightState.UNCERTAIN_LIVE ||
                analysis.markers.isNotEmpty()
        }
    }
    val totalMarkerHits = remember(analyzedTurns, partialAnalysis) {
        analyzedTurns.sumOf { (_, analysis) -> analysis.markers.size } + partialAnalysis.markers.size
    }

    val filteredTurns = remember(analyzedTurns, selectedFilter) {
        when (selectedFilter) {
            HighlightFilterMode.ALL -> analyzedTurns
            HighlightFilterMode.DOUBTS -> analyzedTurns.filter { (turn, _) ->
                turn.highlightState == ChatTurnHighlightState.DOUBT_CONFIRMED ||
                    turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT
            }
            HighlightFilterMode.MARKERS -> analyzedTurns.filter { (turn, analysis) ->
                turn.highlightState != ChatTurnHighlightState.NEUTRAL || analysis.markers.isNotEmpty()
            }
            HighlightFilterMode.NEUTRAL -> analyzedTurns.filter { (turn, analysis) ->
                turn.highlightState == ChatTurnHighlightState.NEUTRAL && analysis.markers.isEmpty()
            }
        }
    }

    val meterAccent by animateColorAsState(
        targetValue = when {
            uiState.uncertaintyIntensity >= 0.72f -> RoseError
            uiState.uncertaintyIntensity >= 0.42f -> AmberWarning
            uiState.uncertaintyIntensity >= 0.20f -> ElectricCyan
            else -> EmeraldSuccess
        },
        animationSpec = tween(durationMillis = 260),
        label = "highlight_meter_accent"
    )
    val animatedIntensity by animateFloatAsState(
        targetValue = uiState.uncertaintyIntensity.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260),
        label = "highlight_meter_progress"
    )

    val sampleDoubtText = stringResource(R.string.highlight_sample_doubt)
    val sampleAmbiguousText = stringResource(R.string.highlight_sample_ambiguous)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("realtime_highlight_screen")
    ) {
        val horizontalPadding = if (maxWidth >= 600.dp) 24.dp else 16.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = horizontalPadding)
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("highlight_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_realtime_highlight_back),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.realtime_highlight_title),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.realtime_highlight_subtitle),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (uiState.turns.isNotEmpty() || uiState.livePartialText.isNotBlank() || draftInput.isNotBlank()) {
                    IconButton(
                        onClick = onClearStream,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("highlight_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = stringResource(R.string.cd_highlight_clear_stream),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Telemetry & Legend Card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, meterAccent.copy(alpha = 0.42f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("highlight_telemetry_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(meterAccent)
                            )
                            Text(
                                text = uiState.uncertaintyLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = meterAccent,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("highlight_uncertainty_label")
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = meterAccent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${(animatedIntensity * 100).roundToInt()}% uncertainty • $totalMarkerHits markers",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = meterAccent,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { animatedIntensity },
                        color = meterAccent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .testTag("highlight_uncertainty_meter")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MarkerLegendPill(
                            label = stringResource(R.string.highlight_legend_doubt_span),
                            color = AmberWarning
                        )
                        MarkerLegendPill(
                            label = stringResource(R.string.highlight_legend_uncertainty),
                            color = ElectricCyan
                        )
                        MarkerLegendPill(
                            label = stringResource(R.string.highlight_legend_question),
                            color = NeonViolet
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Filter Chips Row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(HighlightFilterMode.entries) { mode ->
                    val count = when (mode) {
                        HighlightFilterMode.ALL -> analyzedTurns.size
                        HighlightFilterMode.DOUBTS -> doubtTurnsCount
                        HighlightFilterMode.MARKERS -> markerTurnsCount
                        HighlightFilterMode.NEUTRAL -> analyzedTurns.size - markerTurnsCount
                    }
                    val labelText = when (mode) {
                        HighlightFilterMode.ALL -> "${stringResource(R.string.highlight_filter_all)} ($count)"
                        HighlightFilterMode.DOUBTS -> "${stringResource(R.string.highlight_filter_doubts)} ($count)"
                        HighlightFilterMode.MARKERS -> "${stringResource(R.string.highlight_filter_markers)} ($count)"
                        HighlightFilterMode.NEUTRAL -> "${stringResource(R.string.highlight_filter_neutral)} ($count)"
                    }
                    FilterChip(
                        selected = selectedFilter == mode,
                        onClick = { selectedFilter = mode },
                        label = {
                            Text(
                                text = labelText,
                                fontSize = 12.sp,
                                fontWeight = if (selectedFilter == mode) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.20f),
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("highlight_filter_${mode.testTagSuffix}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Scrollable Processed Text & Real-Time Stream
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("highlight_stream_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                // Live Partial Streaming Banner
                if (uiState.livePartialText.isNotBlank() ||
                    uiState.listeningState == ListeningState.LISTENING ||
                    uiState.isAnalyzing
                ) {
                    item(key = "live_partial_stream") {
                        LivePartialStreamCard(
                            partialText = uiState.livePartialText,
                            highlightState = uiState.livePartialHighlight,
                            analysis = partialAnalysis,
                            isAnalyzing = uiState.isAnalyzing,
                            isListening = uiState.listeningState == ListeningState.LISTENING
                        )
                    }
                }

                if (filteredTurns.isEmpty() && uiState.livePartialText.isBlank()) {
                    item(key = "highlight_empty_state") {
                        HighlightEmptyStateCard(
                            hasHiddenTurns = analyzedTurns.isNotEmpty(),
                            sampleDoubtText = sampleDoubtText,
                            sampleAmbiguousText = sampleAmbiguousText,
                            onTrySample = { sample ->
                                onDraftChange(sample)
                            },
                            onResetFilter = { selectedFilter = HighlightFilterMode.ALL }
                        )
                    }
                } else {
                    items(
                        items = filteredTurns,
                        key = { (turn, _) -> turn.id }
                    ) { (turn, analysis) ->
                        ProcessedTurnHighlightCard(
                            turn = turn,
                            analysis = analysis,
                            formattedTime = timeFormatter.format(Date(turn.timestamp)),
                            onInspectDoubt = onInspectDoubt
                        )
                    }
                }
            }

            // Voice Recording Status & Permission / API Conversion Feedback
            val activeRecording = uiState.chatVoiceState as? ChatVoiceInputState.Recording
            val isTranscribingVoice = uiState.chatVoiceState is ChatVoiceInputState.Transcribing
            val voiceErrorState = uiState.chatVoiceState as? ChatVoiceInputState.Error
            val permissionDeniedState = uiState.chatVoiceState as? ChatVoiceInputState.PermissionDenied

            AnimatedVisibility(
                visible = permissionDeniedState != null ||
                    activeRecording != null ||
                    isTranscribingVoice ||
                    voiceErrorState != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    permissionDeniedState?.let { denied ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = RoseError.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("highlight_mic_permission_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.chat_mic_permission_title),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = RoseError,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onDismissVoiceBanner,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("highlight_dismiss_permission_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.cd_dismiss_mic_permission),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                                if (denied.permanentlyDenied) {
                                    FilledTonalButton(
                                        onClick = onOpenAppSettings,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("highlight_open_settings_button")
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
                                        onClick = onRequestMicPermission,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricCyan,
                                            contentColor = Slate950
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("highlight_grant_mic_button")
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

                    activeRecording?.let { rec ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ElectricCyan.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("highlight_recording_banner")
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
                                            text = "Recording Mic Audio • ${rec.elapsedSeconds}s (${rec.modeLabel})",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = ElectricCyan,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                        if (rec.partialTranscript.isNotBlank()) {
                                            Text(
                                                text = rec.partialTranscript,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = MaterialTheme.colorScheme.onSurface
                                                ),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = onStopRecording,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(EmeraldSuccess.copy(alpha = 0.18f))
                                            .testTag("highlight_stop_recording_inline_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = stringResource(R.string.cd_stop_recording),
                                            tint = EmeraldSuccess
                                        )
                                    }
                                    IconButton(
                                        onClick = onCancelRecording,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("highlight_cancel_recording_button")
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
                            shape = RoundedCornerShape(14.dp),
                            color = AmberWarning.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("highlight_transcribing_banner")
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
                                    text = stringResource(R.string.recording_sending_to_api),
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
                            shape = RoundedCornerShape(14.dp),
                            color = RoseError.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.38f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("highlight_recording_error_banner")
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
                                    onClick = onDismissVoiceBanner,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.cd_dismiss_mic_permission),
                                        tint = RoseError
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Real-Time Input, Start Recording Button & Live Highlight Composer
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (activeRecording != null) {
                                    onStopRecording()
                                } else {
                                    onStartRecording()
                                }
                            },
                            enabled = !isTranscribingVoice,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeRecording != null) RoseError else ElectricCyan,
                                contentColor = if (activeRecording != null) Color.White else Slate950
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("highlight_start_recording_button")
                        ) {
                            Icon(
                                imageVector = if (activeRecording != null) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = if (activeRecording != null) {
                                    stringResource(R.string.cd_stop_recording)
                                } else {
                                    stringResource(R.string.cd_start_recording)
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (activeRecording != null) {
                                    stringResource(R.string.action_stop_recording)
                                } else {
                                    stringResource(R.string.action_start_recording)
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draftInput,
                            onValueChange = onDraftChange,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.highlight_input_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draftInput.isNotBlank()) {
                                        onSubmitDraft(draftInput)
                                    }
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("highlight_realtime_input")
                        )

                        IconButton(
                            onClick = {
                                if (draftInput.isNotBlank()) {
                                    onSubmitDraft(draftInput)
                                }
                            },
                            enabled = draftInput.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (draftInput.isNotBlank()) ElectricCyan
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .testTag("highlight_analyze_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.cd_highlight_analyze_button),
                                tint = if (draftInput.isNotBlank()) Slate950 else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Doubt Detail Inspection Dialog when tapping an Inspect button
    uiState.selectedDoubtForDetail?.let { detailDoubt ->
        val clarificationQuestions = remember(detailDoubt.id) {
            ListeningStateManager.getClarificationQuestionsForDoubt(detailDoubt)
        }
        Dialog(
            onDismissRequest = onDismissDoubtDetail,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 640.dp)
                    .padding(vertical = 24.dp)
                    .testTag("highlight_detail_dialog"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Detected Doubt Analysis",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        IconButton(
                            onClick = onDismissDoubtDetail,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    DoubtCard(
                        doubt = detailDoubt,
                        initialExpandedDetailed = true
                    )

                    if (clarificationQuestions.isNotEmpty()) {
                        ClarificationQuestionsPanel(
                            questions = clarificationQuestions,
                            topic = detailDoubt.topic,
                            isBusy = uiState.isAnalyzing,
                            onQuestionClick = { q -> onAskClarification(q, detailDoubt) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LivePartialStreamCard(
    partialText: String,
    highlightState: ChatTurnHighlightState,
    analysis: ProcessedTextAnalysis,
    isAnalyzing: Boolean,
    isListening: Boolean
) {
    val accent = when {
        highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT -> RoseError
        highlightState == ChatTurnHighlightState.DOUBT_CONFIRMED || analysis.flaggedRanges.isNotEmpty() -> AmberWarning
        analysis.hasUncertaintySignals -> ElectricCyan
        else -> NeonViolet
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.11f)),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.58f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("highlight_live_partial_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isAnalyzing) Icons.Default.Psychology else Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.highlight_live_stream_label),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    )
                }

                if (isListening || isAnalyzing) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = if (isAnalyzing) "AI CHECKING" else "MIC ACTIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (partialText.isBlank()) {
                Text(
                    text = "Listening for speech… spoken phrases and uncertainty markers will highlight here in real time.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag("highlight_live_partial_text")
                )
            } else {
                val annotated = remember(partialText, analysis, accent) {
                    DoubtSegmentHighlighter.buildMultiMarkerAnnotatedString(
                        text = partialText,
                        analysis = analysis,
                        doubtBackground = AmberWarning.copy(alpha = 0.24f),
                        doubtForeground = AmberWarning,
                        uncertaintyBackground = ElectricCyan.copy(alpha = 0.26f),
                        uncertaintyForeground = ElectricCyan,
                        questionCueBackground = NeonViolet.copy(alpha = 0.24f),
                        questionCueForeground = NeonViolet
                    )
                }
                SelectionContainer {
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 24.sp
                        ),
                        modifier = Modifier.testTag("highlight_live_partial_text")
                    )
                }
            }

            AnimatedVisibility(
                visible = analysis.markers.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    analysis.markers.forEachIndexed { idx, marker ->
                        val chipTint = markerColor(marker.category)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = chipTint.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, chipTint.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("highlight_live_marker_chip_$idx")
                        ) {
                            Text(
                                text = "${marker.label}: \"${marker.text}\"",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = chipTint,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProcessedTurnHighlightCard(
    turn: LiveChatTurn,
    analysis: ProcessedTextAnalysis,
    formattedTime: String,
    onInspectDoubt: (Long) -> Unit
) {
    val accent = when (turn.highlightState) {
        ChatTurnHighlightState.AMBIGUOUS_DOUBT -> RoseError
        ChatTurnHighlightState.DOUBT_CONFIRMED -> AmberWarning
        ChatTurnHighlightState.UNCERTAIN_LIVE -> ElectricCyan
        ChatTurnHighlightState.NEUTRAL -> if (analysis.markers.isNotEmpty()) {
            ElectricCyan
        } else {
            MaterialTheme.colorScheme.outline
        }
    }
    val statusBadgeLabel = when (turn.highlightState) {
        ChatTurnHighlightState.AMBIGUOUS_DOUBT -> "Ambiguous Doubt"
        ChatTurnHighlightState.DOUBT_CONFIRMED -> "Doubt Detected"
        ChatTurnHighlightState.UNCERTAIN_LIVE -> "Uncertainty Signal"
        ChatTurnHighlightState.NEUTRAL -> if (analysis.markers.isNotEmpty()) "Marker Flagged" else "Clear Speech"
    }

    val doubtHighlightColor = if (turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT) {
        RoseError
    } else {
        AmberWarning
    }

    val annotatedText = remember(turn.text, analysis, doubtHighlightColor) {
        DoubtSegmentHighlighter.buildMultiMarkerAnnotatedString(
            text = turn.text,
            analysis = analysis,
            doubtBackground = doubtHighlightColor.copy(alpha = 0.24f),
            doubtForeground = doubtHighlightColor,
            uncertaintyBackground = ElectricCyan.copy(alpha = 0.26f),
            uncertaintyForeground = ElectricCyan,
            questionCueBackground = NeonViolet.copy(alpha = 0.24f),
            questionCueForeground = NeonViolet
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (turn.highlightState == ChatTurnHighlightState.NEUTRAL && analysis.markers.isEmpty()) {
                MaterialTheme.colorScheme.surface
            } else {
                accent.copy(alpha = 0.08f)
            }
        ),
        border = BorderStroke(
            width = if (turn.highlightState == ChatTurnHighlightState.NEUTRAL) 1.dp else 1.3.dp,
            color = accent.copy(alpha = if (turn.highlightState == ChatTurnHighlightState.NEUTRAL) 0.3f else 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("highlight_turn_card_${turn.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = statusBadgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        val topicLabel = turn.doubtTopic?.takeIf { it.isNotBlank() } ?: turn.subject?.takeIf { it.isNotBlank() }
                        if (topicLabel != null) {
                            Text(
                                text = topicLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }

                    Text(
                        text = "$formattedTime • ${(turn.uncertaintyScore * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.5.sp
                        )
                    )
                }

                SelectionContainer {
                    Text(
                        text = annotatedText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp
                        ),
                        modifier = Modifier.testTag("highlight_turn_text_${turn.id}")
                    )
                }

                if (analysis.markers.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        analysis.markers.forEachIndexed { idx, marker ->
                            val tint = markerColor(marker.category)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = tint.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, tint.copy(alpha = 0.4f)),
                                modifier = Modifier.testTag("highlight_turn_marker_${turn.id}_$idx")
                            ) {
                                Text(
                                    text = "${marker.label}: \"${marker.text}\"",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = tint,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (turn.doubtId != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { onInspectDoubt(turn.doubtId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("highlight_inspect_doubt_${turn.doubtId}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_inspect_doubt),
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HighlightEmptyStateCard(
    hasHiddenTurns: Boolean,
    sampleDoubtText: String,
    sampleAmbiguousText: String,
    onTrySample: (String) -> Unit,
    onResetFilter: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("highlight_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = ElectricCyan.copy(alpha = 0.14f),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (hasHiddenTurns) Icons.Default.HelpOutline else Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Text(
                text = if (hasHiddenTurns) {
                    "No utterances match this filter"
                } else {
                    stringResource(R.string.highlight_empty_title)
                },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )

            Text(
                text = if (hasHiddenTurns) {
                    "Switch back to All to inspect every processed utterance and marker."
                } else {
                    stringResource(R.string.highlight_empty_subtitle)
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )

            if (hasHiddenTurns) {
                Button(
                    onClick = onResetFilter,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = Slate950
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Show All Utterances",
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        onClick = { onTrySample(sampleDoubtText) },
                        shape = RoundedCornerShape(12.dp),
                        color = AmberWarning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("highlight_sample_chip_0")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Preview: \"$sampleDoubtText\"",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = AmberWarning,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    Surface(
                        onClick = { onTrySample(sampleAmbiguousText) },
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("highlight_sample_chip_1")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Preview: \"$sampleAmbiguousText\"",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkerLegendPill(
    label: String,
    color: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

private fun markerColor(category: MarkerCategory): Color = when (category) {
    MarkerCategory.DOUBT_SPAN -> AmberWarning
    MarkerCategory.HESITATION_MARKER -> ElectricCyan
    MarkerCategory.QUESTION_TOKEN -> NeonViolet
    MarkerCategory.CLARIFICATION_NEEDED -> RoseError
}

private tailrec fun findHighlightHostActivity(context: Context): Activity? = when (context) {
    is Activity -> context
    is ContextWrapper -> findHighlightHostActivity(context.baseContext)
    else -> null
}

private fun openHighlightAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
