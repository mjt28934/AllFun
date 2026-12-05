package app.allfun

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.allfun.data.download.DownloadNavigation
import app.allfun.data.update.LibraryUpdateNavigation
import app.allfun.ui.AllFunRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // The system's light/dark answer is not the app's: AllFun is dark-first and the
        // theme can be the opposite of the phone. Transparent scrims keep the page colour,
        // and the icon tint starts dark-first so the clock is legible from the first frame;
        // AllFunTheme then re-applies the right tint for a light palette.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val container = (application as AllFunApp).container
        // A tap on a finished-download notification asks for one title. The activity is often
        // already alive, so the request is published both here and in onNewIntent instead of
        // relying on the launch intent alone.
        readDownloadIntent(intent)
        setContent {
            AllFunRoot(container)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readDownloadIntent(intent)
    }

    private fun readDownloadIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATES, false) == true) {
            LibraryUpdateNavigation.open()
            intent.removeExtra(EXTRA_OPEN_UPDATES)
        }
        val mediaId = intent?.getStringExtra(EXTRA_MEDIA_ID)?.takeIf { it.isNotBlank() }
            ?: return
        DownloadNavigation.open(mediaId)
        // Consume it so a configuration change or a re-delivered intent does not navigate
        // again to a title the user has already left.
        intent.removeExtra(EXTRA_MEDIA_ID)
    }

    companion object {
        /** Set by a finished-download notification; read here to open that title. */
        const val EXTRA_MEDIA_ID = "app.allfun.extra.MEDIA_ID"

        /** Set by a new-chapters notification; read here to open the Library updates page. */
        const val EXTRA_OPEN_UPDATES = "app.allfun.extra.OPEN_UPDATES"
    }
}
