package app.allfun.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.allfun.data.download.DownloadStorage

/**
 * The system folder picker, with the grant persisted before [onPicked] runs. Keeping the
 * permission here means the same action works from setup and from Settings, and a provider
 * that refuses the grant is treated as "no folder chosen" instead of a silent setting.
 */
@Composable
fun rememberDownloadFolderPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    val storage = remember(context) { DownloadStorage(context) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null && storage.adopt(uri)) onPicked(uri)
    }
    return { launcher.launch(null) }
}
