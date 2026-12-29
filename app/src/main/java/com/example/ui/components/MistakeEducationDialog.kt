package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold

// Backward-compatible aliases pointing to the core Single Source of Truth
// so both UI popups and offline PDF reports always render identical Turkish copy.
typealias MistakeEducationTopic = com.example.core.chess.MistakeEducationTopic
typealias MistakeEducationCatalog = com.example.core.chess.MistakeEducationCatalog

@Composable
fun MistakeEducationModal(
    topic: MistakeEducationTopic,
    onDismiss: () -> Unit,
    extraStatsText: String? = null,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val enterAnim = remember(topic) { Animatable(0f) }
    LaunchedEffect(topic) {
        enterAnim.snapTo(0f)
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = LichessSurface,
            border = BorderStroke(1.dp, LichessBorder),
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .graphicsLayer {
                    val p = enterAnim.value
                    alpha = p.coerceIn(0f, 1f)
                    val s = 0.92f + 0.08f * p
                    scaleX = s
                    scaleY = s
                }
                .testTag("mistake_education_modal")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AnimatedEducationBulbIcon(
                        tint = WalnutGold,
                        size = 24.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        topic.badgeText?.let { badge ->
                            Surface(
                                color = LichessRoseContainer,
                                shape = RoundedCornerShape(7.dp)
                            ) {
                                Text(
                                    text = badge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = LichessRoseAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = topic.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mistake_education_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Eğitim penceresini kapat",
                            tint = TextMuted
                        )
                    }
                }

                EducationBlockCard(
                    stepTitle = "1. Bu nedir?",
                    body = topic.whatIsIt,
                    icon = Icons.Outlined.School,
                    accent = ActionBlueAccent
                )

                EducationBlockCard(
                    stepTitle = "2. Oyunlarında neden oluşuyor?",
                    body = topic.whyInYourGames,
                    icon = Icons.Outlined.Psychology,
                    accent = WalnutGold
                )

                EducationBlockCard(
                    stepTitle = "3. Nasıl geliştirirsin?",
                    body = topic.howToImprove,
                    icon = Icons.Outlined.Lightbulb,
                    accent = EvalGoodGreen
                )

                extraStatsText?.takeIf { it.isNotBlank() }?.let { stats ->
                    Surface(
                        color = LichessSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stats,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (primaryActionLabel != null && onPrimaryAction != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onPrimaryAction()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EvalGoodGreen,
                            contentColor = Color(0xFF062111)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("mistake_education_primary_action")
                    ) {
                        Text(primaryActionLabel, fontWeight = FontWeight.Bold)
                    }
                }

                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onSecondaryAction()
                        },
                        border = BorderStroke(1.dp, ActionBlueAccent.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ActionBlueAccent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("mistake_education_secondary_action")
                    ) {
                        Text(secondaryActionLabel, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun EducationBlockCard(
    stepTitle: String,
    body: String,
    icon: ImageVector,
    accent: Color
) {
    Surface(
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stepTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                lineHeight = 19.sp
            )
        }
    }
}
