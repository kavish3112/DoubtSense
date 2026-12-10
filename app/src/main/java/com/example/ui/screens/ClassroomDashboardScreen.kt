package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.ClassroomInsightEngine
import com.example.ai.OperatingModeController
import com.example.data.local.DoubtDatabase
import com.example.data.repository.ClassroomRepository
import com.example.service.ListeningState
import com.example.service.ListeningStateManager
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun ClassroomDashboardScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val db = remember(context) { DoubtDatabase.getInstance(context) }
    val classroomRepo = remember(db) { ClassroomRepository(db.classroomDao()) }
    val latestSession by classroomRepo.latestSession.collectAsState(initial = null)
    val aggregatedDoubtsFlow = remember(latestSession?.id) {
        latestSession?.let { classroomRepo.observeAggregatedDoubts(it.id) } ?: flowOf(emptyList())
    }
    val aggregatedDoubts by aggregatedDoubtsFlow.collectAsState(initial = emptyList())
    val classroomConsentGranted by OperatingModeController.classroomConsentGranted.collectAsState()
    val listeningState by ListeningStateManager.listeningState.collectAsState()

    var draftTitle by remember { mutableStateOf("Lecture Session") }
    var draftSubject by remember { mutableStateOf("Machine Learning") }
    var editableReport by remember(latestSession?.id, latestSession?.reportSummary) {
        mutableStateOf(
            latestSession?.reportSummary?.ifBlank {
                ClassroomInsightEngine.buildInsightReport(
                    latestSession?.sessionTitle ?: "Classroom Lecture",
                    aggregatedDoubts
                ).anonymisedDraftReport
            }.orEmpty()
        )
    }

    LaunchedEffect(latestSession?.id, aggregatedDoubts) {
        val current = latestSession
        if (current != null && current.reportStatus != "APPROVED") {
            editableReport = ClassroomInsightEngine.buildInsightReport(
                current.sessionTitle,
                aggregatedDoubts
            ).anonymisedDraftReport
        }
    }

    val coroutineScope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("classroom_dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("classroom_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_classroom_back)
                    )
                }
                Icon(
                    imageVector = Icons.Default.School,
                    contentDescription = null,
                    tint = EmeraldSuccess,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.classroom_dashboard_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )
                    Text(
                        text = stringResource(R.string.classroom_privacy_tagline),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }

        // Visible Privacy & Participant Consent Banner
        item {
            val activeListening = listeningState == ListeningState.LISTENING ||
                listeningState == ListeningState.PROCESSING
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (classroomConsentGranted) EmeraldSuccess.copy(alpha = 0.14f) else AmberWarning.copy(alpha = 0.14f),
                border = BorderStroke(
                    1.dp,
                    if (classroomConsentGranted) EmeraldSuccess.copy(alpha = 0.45f) else AmberWarning.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("classroom_consent_indicator")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = if (classroomConsentGranted) EmeraldSuccess else AmberWarning,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = buildString {
                            append(
                                if (classroomConsentGranted) {
                                    "Participant consent confirmed. Signals are anonymised with zero student ranking or personal tracking."
                                } else {
                                    "Confirm participant consent in Classroom Mode before starting a session."
                                }
                            )
                            if (activeListening) {
                                append(" LIVE RECORDING INDICATOR VISIBLE.")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
            }
        }

        // Teacher / Organizer Session Controls
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val active = latestSession?.isActive == true
                    Text(
                        text = if (active) {
                            "Active Session: ${latestSession?.sessionTitle} (${latestSession?.subject})"
                        } else {
                            "Start Anonymised Classroom Session"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    if (!active) {
                        OutlinedTextField(
                            value = draftTitle,
                            onValueChange = { draftTitle = it },
                            label = { Text("Session Title") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classroom_session_title_input")
                        )
                        OutlinedTextField(
                            value = draftSubject,
                            onValueChange = { draftSubject = it },
                            label = { Text("Subject") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classroom_session_subject_input")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                coroutineScope.launch(Dispatchers.IO) {
                                    if (active) {
                                        latestSession?.let { classroomRepo.endSession(it.id) }
                                    } else {
                                        classroomRepo.startSession(
                                            title = draftTitle,
                                            subject = draftSubject,
                                            consentConfirmed = classroomConsentGranted
                                        )
                                    }
                                }
                            },
                            enabled = active || classroomConsentGranted,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) RoseError else EmeraldSuccess,
                                contentColor = MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("classroom_session_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (active) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (active) "End Session" else "Start Session",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Aggregated Confusion Clusters (No Student Ranking / PII)
        item {
            Text(
                text = "Anonymised Concept Clusters (${aggregatedDoubts.size})",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = ElectricCyan
                )
            )
        }

        if (aggregatedDoubts.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No aggregated confusion signals yet for the current session.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        } else {
            items(aggregatedDoubts, key = { it.id }) { cluster ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (cluster.requiresRevisit) AmberWarning.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("classroom_cluster_${cluster.conceptId}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = cluster.conceptTitle,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = "${cluster.occurrenceCount} signals",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = if (cluster.requiresRevisit) AmberWarning else ElectricCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Text(
                            text = "${cluster.subject} • ${cluster.confusionCategory}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        if (cluster.requiresRevisit) {
                            Text(
                                text = "Recommended to revisit in class",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = AmberWarning,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }
        }

        // Teacher Report Review & Approval + Retention Control
        latestSession?.let { session ->
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Session Report (${session.reportStatus})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            if (session.reportStatus == "APPROVED") {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Approved",
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = editableReport,
                            onValueChange = { editableReport = it },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classroom_report_editor")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    coroutineScope.launch(Dispatchers.IO) {
                                        classroomRepo.approveReport(session.id, editableReport)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("classroom_approve_report_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Approve Report", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_SUBJECT, "Classroom Report: ${session.sessionTitle}")
                                        putExtra(android.content.Intent.EXTRA_TEXT, editableReport)
                                    }
                                    context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Anonymised Report"))
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("classroom_share_report_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share Report", modifier = Modifier.size(16.dp))
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch(Dispatchers.IO) {
                                    classroomRepo.clearAllClassroomData()
                                }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("classroom_delete_data_button")
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete All Classroom Data (Privacy Control)")
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}
