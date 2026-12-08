package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSuccess

/**
 * Ambient Siri/Assistant-style pulsing orb indicating whether DoubtSense is actively
 * listening in standby for the user's configured wake nickname.
 */
@Composable
fun WakeWordPulseOrb(
    isListening: Boolean,
    batterySaverActive: Boolean = false,
    orbSize: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val activeDesc = stringResource(R.string.wake_pulse_active_cd)
    val inactiveDesc = stringResource(R.string.wake_pulse_inactive_cd)
    val pulseDuration = if (batterySaverActive) 2800 else 1450

    Box(
        modifier = modifier
            .size(orbSize)
            .semantics {
                contentDescription = if (isListening) activeDesc else inactiveDesc
            }
            .testTag("wake_listening_pulse_orb"),
        contentAlignment = Alignment.Center
    ) {
        if (isListening) {
            val infiniteTransition = rememberInfiniteTransition(label = "wake_word_pulse_orb")
            val ring1Progress by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "wake_ring_1"
            )
            val ring2Progress by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = pulseDuration,
                        delayMillis = pulseDuration / 2,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Restart
                ),
                label = "wake_ring_2"
            )
            val coreScale by infiniteTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = pulseDuration / 2, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "wake_core_scale"
            )
            val glowAlpha by infiniteTransition.animateFloat(
                initialValue = 0.20f,
                targetValue = 0.44f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = pulseDuration / 2, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "wake_glow_alpha"
            )

            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .testTag("wake_word_pulse_rings")
            ) {
                val maxR = size.minDimension / 2f
                val minR = maxR * 0.44f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            EmeraldSuccess.copy(alpha = glowAlpha),
                            ElectricCyan.copy(alpha = glowAlpha * 0.45f),
                            Color.Transparent
                        )
                    ),
                    radius = maxR
                )

                val r1 = minR + (maxR - minR) * ring1Progress
                drawCircle(
                    color = EmeraldSuccess.copy(alpha = (1f - ring1Progress).coerceIn(0f, 1f) * 0.72f),
                    radius = r1,
                    style = Stroke(width = 1.8.dp.toPx())
                )

                val r2 = minR + (maxR - minR) * ring2Progress
                drawCircle(
                    color = ElectricCyan.copy(alpha = (1f - ring2Progress).coerceIn(0f, 1f) * 0.56f),
                    radius = r2,
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }

            Surface(
                shape = CircleShape,
                color = EmeraldSuccess.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.75f)),
                modifier = Modifier
                    .size(orbSize * 0.66f)
                    .scale(coreScale)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = null,
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.size(orbSize * 0.66f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/**
 * Compact pulsing "LISTENING" badge displayed beside the wake nickname when standby is active.
 */
@Composable
fun WakeWordLiveBadge(
    isListening: Boolean,
    batterySaverActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isListening,
        enter = fadeIn() + scaleIn(initialScale = 0.85f),
        exit = fadeOut() + scaleOut(targetScale = 0.85f),
        modifier = modifier
    ) {
        val pulseDuration = if (batterySaverActive) 2200 else 950
        val dotTransition = rememberInfiniteTransition(label = "wake_live_dot")
        val dotScale by dotTransition.animateFloat(
            initialValue = 0.75f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_scale"
        )
        val dotAlpha by dotTransition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = EmeraldSuccess.copy(alpha = 0.16f),
            border = BorderStroke(0.75.dp, EmeraldSuccess.copy(alpha = 0.5f)),
            modifier = Modifier.testTag("wake_pulse_live_badge")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .scale(dotScale)
                        .clip(CircleShape)
                        .background(EmeraldSuccess.copy(alpha = dotAlpha))
                )
                Text(
                    text = stringResource(R.string.wake_pulse_live_badge),
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = EmeraldSuccess,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        letterSpacing = 0.6.sp
                    )
                )
            }
        }
    }
}
