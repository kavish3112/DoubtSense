package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.ConversationAnalysisScope
import com.example.ai.OperatingMode
import com.example.ai.OperatingModeController
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NeonViolet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OperatingModeSelectorCard(
    activeMode: OperatingMode,
    conversationScope: ConversationAnalysisScope,
    universalConsentGranted: Boolean,
    classroomConsentGranted: Boolean,
    isMicListening: Boolean,
    onSelectMode: (OperatingMode) -> Unit,
    onSelectConversationScope: (ConversationAnalysisScope) -> Unit,
    onToggleUniversalConsent: (Boolean) -> Unit,
    onToggleClassroomConsent: (Boolean) -> Unit,
    onOpenClassroomDashboard: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val canListen = OperatingModeController.canStartAmbientListening(
        mode = activeMode,
        scope = conversationScope,
        classroomConsent = classroomConsentGranted,
        universalConsent = universalConsentGranted
    )
    val consentBannerText = OperatingModeController.getConsentStatusBannerText(
        mode = activeMode,
        scope = conversationScope,
        classroomConsent = classroomConsentGranted,
        universalConsent = universalConsentGranted,
        isMicActive = isMicListening
    )
    val accentColor = when (activeMode) {
        OperatingMode.PERSONAL_LEARNING -> ElectricCyan
        OperatingMode.UNIVERSAL_CONVERSATION -> NeonViolet
        OperatingMode.CLASSROOM_INTELLIGENCE -> EmeraldSuccess
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("operating_mode_selector_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Default.Psychology,
                        contentDescription = stringResource(R.string.operating_modes_title),
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.operating_modes_title),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }

                if (isMicListening) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldSuccess.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("active_listening_consent_indicator")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = stringResource(R.string.mic_indicator_listening_visible),
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Mic Visible",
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

            // Three interactive mode switcher cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OperatingMode.entries.forEach { mode ->
                    val selected = activeMode == mode
                    val modeColor = when (mode) {
                        OperatingMode.PERSONAL_LEARNING -> ElectricCyan
                        OperatingMode.UNIVERSAL_CONVERSATION -> NeonViolet
                        OperatingMode.CLASSROOM_INTELLIGENCE -> EmeraldSuccess
                    }
                    val modeIcon = when (mode) {
                        OperatingMode.PERSONAL_LEARNING -> Icons.Default.Psychology
                        OperatingMode.UNIVERSAL_CONVERSATION -> Icons.Default.Groups
                        OperatingMode.CLASSROOM_INTELLIGENCE -> Icons.Default.School
                    }
                    val cardTag = when (mode) {
                        OperatingMode.PERSONAL_LEARNING -> "mode_card_personal_learning"
                        OperatingMode.UNIVERSAL_CONVERSATION -> "mode_card_universal_conversation"
                        OperatingMode.CLASSROOM_INTELLIGENCE -> "mode_card_classroom_intelligence"
                    }
                    Surface(
                        onClick = { onSelectMode(mode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) modeColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) modeColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .minimumInteractiveComponentSize()
                            .testTag(cardTag)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = mode.displayName,
                                tint = if (selected) modeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = mode.shortLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) modeColor else MaterialTheme.colorScheme.onSurface
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Mode subtitle
            Text(
                text = activeMode.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp
                )
            )

            // Mode-specific scope & explicit consent controls
            if (activeMode == OperatingMode.UNIVERSAL_CONVERSATION) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = conversationScope == ConversationAnalysisScope.OWN_SPEECH_ONLY,
                        onClick = { onSelectConversationScope(ConversationAnalysisScope.OWN_SPEECH_ONLY) },
                        label = { Text(stringResource(R.string.universal_scope_own_speech), fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.22f),
                            selectedLabelColor = NeonViolet
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("universal_scope_own_speech_chip")
                    )
                    FilterChip(
                        selected = conversationScope == ConversationAnalysisScope.CONSENTING_CONVERSATION,
                        onClick = { onSelectConversationScope(ConversationAnalysisScope.CONSENTING_CONVERSATION) },
                        label = { Text(stringResource(R.string.universal_scope_consenting), fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Groups,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.22f),
                            selectedLabelColor = NeonViolet
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("universal_scope_consenting_chip")
                    )
                }

                if (conversationScope == ConversationAnalysisScope.CONSENTING_CONVERSATION) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.universal_consent_toggle_label),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = universalConsentGranted,
                                onCheckedChange = onToggleUniversalConsent,
                                colors = SwitchDefaults.colors(checkedTrackColor = NeonViolet),
                                modifier = Modifier.testTag("universal_consent_switch")
                            )
                        }
                    }
                }
            } else if (activeMode == OperatingMode.CLASSROOM_INTELLIGENCE) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (classroomConsentGranted) EmeraldSuccess.copy(alpha = 0.45f) else AmberWarning.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (classroomConsentGranted) Icons.Default.VerifiedUser else Icons.Default.Security,
                                contentDescription = null,
                                tint = if (classroomConsentGranted) EmeraldSuccess else AmberWarning,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.classroom_consent_toggle_label),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = classroomConsentGranted,
                            onCheckedChange = onToggleClassroomConsent,
                            colors = SwitchDefaults.colors(checkedTrackColor = EmeraldSuccess),
                            modifier = Modifier.testTag("classroom_consent_switch")
                        )
                    }
                }
                if (onOpenClassroomDashboard != null) {
                    OutlinedButton(
                        onClick = onOpenClassroomDashboard,
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_classroom_hub_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.School,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.open_classroom_insights),
                            color = EmeraldSuccess,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Consent & privacy status banner
            val statusTint = if (canListen) accentColor else AmberWarning
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = statusTint.copy(alpha = 0.12f),
                border = BorderStroke(0.75.dp, statusTint.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("operating_mode_consent_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = statusTint,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = consentBannerText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = statusTint,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }
    }
}
