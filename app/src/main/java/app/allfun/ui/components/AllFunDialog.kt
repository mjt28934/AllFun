package app.allfun.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.allfun.ui.theme.AllFun

/**
 * The Quiet Reading Room dialog: paper surface, serif title, flat text actions. Used
 * instead of Material's tonal AlertDialog so confirmation flows match the rest of the app.
 */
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
                    .background(
                        color = AllFun.colors.surface1,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = AllFun.colors.textPrimary
                )
                if (!message.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AllFun.colors.textSecondary
                    )
                }
                content?.let {
                    Spacer(Modifier.height(14.dp))
                    it()
                }
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AllFunButton(
                        text = dismissLabel,
                        onClick = onDismiss,
                        variant = AllFunButtonVariant.TEXT
                    )
                    if (onConfirm != null) {
                        Spacer(Modifier.width(4.dp))
                        AllFunButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            variant = if (destructive) AllFunButtonVariant.SECONDARY
                            else AllFunButtonVariant.PRIMARY
                        )
                    }
                }
            }
        }
    }
}
