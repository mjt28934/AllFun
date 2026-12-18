package app.allfun.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalAllFunRadii

/**
 * The Aurora Ink dialog: lifted surface, serif title, flat text actions. Used
 * instead of Material's tonal AlertDialog so confirmation flows match the rest of the app.
 *
 * The body scrolls inside a height cap and the actions wrap onto a second line, so a long
 * message, a multi-line field or a large app text size cannot push the buttons off-screen —
 * before this, the dialog was as tall as its content with no limit and no scroll.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllFunDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: (() -> Unit)?,
    message: String? = null,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    // Leave the status bar, the gesture area and a margin visible around the card.
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp - 120.dp
    val shape = RoundedCornerShape(LocalAllFunRadii.current.group)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .clip(shape)
                    .background(color = AllFun.colors.surface1)
                    .border(1.dp, AllFun.colors.hairline.copy(alpha = 0.8f), shape)
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                // fill = false keeps a short dialog short; the weight only matters once the
                // content is taller than the cap, and then it scrolls instead of overflowing.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = AllFun.colors.textPrimary
                    )
                    if (!message.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        // The dialog's blurb is an editorial aside: serif italic under the
                        // serif heading, against the sans forms and buttons below it.
                        Text(
                            text = message,
                            style = AllFunType.aside,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    content?.let {
                        Spacer(Modifier.height(14.dp))
                        it()
                    }
                }
                Spacer(Modifier.height(20.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AllFunButton(
                        text = dismissLabel,
                        onClick = onDismiss,
                        variant = AllFunButtonVariant.TEXT
                    )
                    if (onConfirm != null) {
                        AllFunButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            variant = if (destructive) AllFunButtonVariant.SECONDARY
                            else AllFunButtonVariant.PRIMARY,
                            // Colour the confirm action itself, not only its outline: a
                            // destructive confirm must not read like the safe primary one.
                            danger = destructive
                        )
                    }
                }
            }
        }
    }
}
