package app.allfun.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.allfun.data.net.UserError
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.LocalAllFunRadii

/**
 * Friendly failure surface. The icon sits in a soft danger-tinted well, the sentence is
 * readable, and the exception text lives behind "Technical details" so support can still
 * diagnose it without exposing a stack trace to someone who only wanted to read a chapter.
 *
 * The block sits in the optical middle of its space when there is room, and scrolls instead
 * of clipping once a long message or a large text scale outgrows it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ErrorState(
    error: UserError,
    onRetry: (() -> Unit)? = null,
    retryLabel: String = "Try again",
    modifier: Modifier = Modifier,
    secondary: Pair<String, () -> Unit>? = null
) {
    var showTechnical by remember { mutableStateOf(false) }
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val viewport = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewport)
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                colors.danger.copy(alpha = 0.22f),
                                colors.danger.copy(alpha = 0.06f)
                            )
                        )
                    )
                    .border(1.dp, colors.danger.copy(alpha = 0.30f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudOff,
                    contentDescription = null,
                    tint = colors.danger,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Something went wrong",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                    }
            )
            if (onRetry != null || secondary != null) {
                Spacer(Modifier.height(22.dp))
                FlowRow(
                    horizontalArrangement =
                        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onRetry != null) {
                        AllFunButton(
                            text = retryLabel,
                            onClick = onRetry,
                            variant = AllFunButtonVariant.PRIMARY
                        )
                    }
                    if (secondary != null) {
                        AllFunButton(
                            text = secondary.first,
                            onClick = secondary.second,
                            variant = AllFunButtonVariant.SECONDARY
                        )
                    }
                }
            }
            val technical = error.technical
            if (!technical.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                AllFunButton(
                    text = if (showTechnical) "Hide technical details" else "Technical details",
                    onClick = { showTechnical = !showTechnical },
                    variant = AllFunButtonVariant.TEXT
                )
                if (showTechnical) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = technical,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .widthIn(max = 340.dp)
                            .clip(RoundedCornerShape(radii.group))
                            .background(colors.surface1)
                            .border(1.dp, colors.hairline, RoundedCornerShape(radii.group))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LoadingState(label: String = "Loading", modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = AllFun.colors.textSecondary
        )
    }
}

/** Small honest note for capabilities that are deliberately not implemented. */
@Composable
fun NoticeCard(
    text: String,
    modifier: Modifier = Modifier,
    critical: Boolean = false
) {
    val tint = if (critical) AllFun.colors.danger
    else AllFun.colors.accent
    Surface(
        color = tint.copy(alpha = 0.09f),
        shape = MaterialTheme.shapes.medium,
        // No gutter of its own: the screen decides it. Carrying one meant a card inside a
        // grid that already inset its items ended up 16 dp further in than its neighbours.
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
