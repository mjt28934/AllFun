package app.allfun.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.settings.AccentPalette
import app.allfun.data.settings.Settings
import app.allfun.data.settings.ThemeMode
import app.allfun.data.settings.ThemeTone
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunChip
import app.allfun.ui.components.Overline
import app.allfun.ui.components.rememberDownloadFolderPicker
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunFonts
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalReduceMotion
import app.allfun.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SetupStep { WELCOME, APPEARANCE, DOWNLOADS, READY }

/**
 * The colophon curtain that covers the first frame after the system splash. It is the same
 * mark as the launcher icon, drawn once at a reading size, so the app appears to set its
 * title page down rather than cutting from one screen to another.
 */
@Composable
fun LaunchCurtain(onFinished: () -> Unit) {
    val colors = AllFun.colors
    val reduceMotion = LocalReduceMotion.current
    var visible by remember { mutableStateOf(true) }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 380, easing = Motion.EaseOut),
        label = "launchCurtain"
    )

    LaunchedEffect(Unit) {
        if (!reduceMotion) delay(620)
        visible = false
        delay(if (reduceMotion) 0 else 400)
        onFinished()
    }

    if (alpha > 0.001f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .background(colors.bg)
                .drawBehind {
                    // The same corner lamplight the rest of the app opens with, pooled
                    // behind the monogram.
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.42f),
                            radius = size.width * 0.72f
                        )
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            ColophonMark()
        }
    }
}

@Composable
private fun ColophonMark(modifier: Modifier = Modifier) {
    val colors = AllFun.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "A",
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = AllFunFonts.Serif,
                fontSize = 84.sp,
                lineHeight = 84.sp
            ),
            color = colors.accent
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .width(44.dp)
                .height(1.dp)
                .background(colors.accent.copy(alpha = 0.7f))
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "ALLFUN",
            style = AllFunType.overline.copy(letterSpacing = 4.sp),
            color = colors.textSecondary
        )
    }
}

/**
 * First run is three short decisions, not a manual: how AllFun should look, where downloads
 * should live, and whether it may speak up. Every choice is written immediately, so the
 * preview behind the sheet is the real theme.
 */
@Composable
fun OnboardingScreen(
    container: AppContainer
) {
    val colors = AllFun.colors
    val settings by container.settings.settings
        .collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(SetupStep.WELCOME) }
    var finishing by remember { mutableStateOf(false) }

    val pickFolder = rememberDownloadFolderPicker { uri ->
        scope.launch {
            val label = container.downloadStorage.displayName(uri)
            container.settings.setDownloadFolder(uri.toString(), label)
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun finish() {
        if (finishing) return
        finishing = true
        if (settings.notifyDownloads && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        scope.launch { container.settings.setOnboardingDone(true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.accent.copy(alpha = if (colors.isDark) 0.20f else 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(0f, 0f),
                        radius = size.width * 0.95f
                    )
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Overline("AllFun · first run", modifier = Modifier.weight(1f))
                if (step != SetupStep.READY) {
                    AllFunButton(
                        text = "Skip",
                        onClick = ::finish,
                        variant = AllFunButtonVariant.TEXT,
                        enabled = !finishing
                    )
                }
            }

            // The middle of the screen changes; the header and the footer stay put, which
            // keeps the three decisions from feeling like a carousel.
            Crossfade(
                targetState = step,
                animationSpec = tween(if (LocalReduceMotion.current) 0 else Motion.MEDIUM),
                label = "setupStep",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { current ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 20.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    when (current) {
                        SetupStep.WELCOME -> WelcomeStep()
                        SetupStep.APPEARANCE -> AppearanceStep(
                            settings = settings,
                            onTheme = { scope.launch { container.settings.setThemeMode(it) } },
                            onTone = { scope.launch { container.settings.setTone(it) } },
                            onAccent = { scope.launch { container.settings.setAccent(it) } }
                        )
                        SetupStep.DOWNLOADS -> DownloadsStep(
                            settings = settings,
                            onPickFolder = pickFolder,
                            onAppStorage = {
                                scope.launch { container.settings.setDownloadFolder(null, null) }
                            },
                            onWifiOnly = {
                                scope.launch { container.settings.setWifiOnlyDownloads(it) }
                            },
                            onNotify = {
                                scope.launch { container.settings.setNotifyDownloads(it) }
                            }
                        )
                        SetupStep.READY -> ReadyStep(settings)
                    }
                }
            }

            StepRules(current = step)

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step != SetupStep.WELCOME) {
                    AllFunButton(
                        text = "Back",
                        onClick = {
                            step = SetupStep.entries[step.ordinal - 1]
                        },
                        variant = AllFunButtonVariant.SECONDARY,
                        enabled = !finishing,
                        fullWidth = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                AllFunButton(
                    text = when (step) {
                        SetupStep.READY -> if (finishing) "Opening…" else "Enter AllFun"
                        else -> "Continue"
                    },
                    onClick = {
                        if (step == SetupStep.READY) finish()
                        else step = SetupStep.entries[step.ordinal + 1]
                    },
                    enabled = !finishing,
                    fullWidth = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "You can change all of this later in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WelcomeStep() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ColophonMark()
        Spacer(Modifier.height(36.dp))
        Text(
            text = "A library that behaves like paper.",
            style = MaterialTheme.typography.displaySmall,
            color = AllFun.colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Manga, light novels and film in one quiet shelf. AllFun keeps what you " +
                "download on your own device and never asks for an account.",
            style = MaterialTheme.typography.bodyLarge,
            color = AllFun.colors.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AppearanceStep(
    settings: Settings,
    onTheme: (ThemeMode) -> Unit,
    onTone: (ThemeTone) -> Unit,
    onAccent: (AccentPalette) -> Unit
) {
    Column {
        StepHeading(
            title = "Make it yours.",
            body = "The page behind this card is already using your choices. Pick a light, " +
                "dark or system look, then warm or cool paper underneath it."
        )
        Spacer(Modifier.height(22.dp))
        StepLabel("Theme")
        Chips(
            options = ThemeMode.entries.toList(),
            selected = settings.themeMode,
            label = {
                when (it) {
                    ThemeMode.SYSTEM -> "System"
                    ThemeMode.DARK -> "Dark"
                    ThemeMode.LIGHT -> "Light"
                }
            },
            onSelect = onTheme
        )
        Spacer(Modifier.height(16.dp))
        StepLabel("Paper")
        Chips(
            options = ThemeTone.entries.toList(),
            selected = settings.tone,
            label = { it.label },
            onSelect = onTone
        )
        Spacer(Modifier.height(16.dp))
        StepLabel("Accent")
        AccentSwatches(selected = settings.accent, onSelect = onAccent)
    }
}

@Composable
private fun DownloadsStep(
    settings: Settings,
    onPickFolder: () -> Unit,
    onAppStorage: () -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onNotify: (Boolean) -> Unit
) {
    val picked = settings.downloadTreeUri != null
    Column {
        StepHeading(
            title = "Keep your downloads.",
            body = "Chapters, books and films are saved as ordinary files. Choose a folder " +
                "and they stay there even if AllFun is uninstalled, and never appear in " +
                "the gallery."
        )
        Spacer(Modifier.height(20.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(AllFun.colors.surface1)
                .border(1.dp, AllFun.colors.hairline, MaterialTheme.shapes.medium)
                .padding(16.dp)
        ) {
            Overline("Destination")
            Spacer(Modifier.height(6.dp))
            Text(
                text = settings.downloadTreeLabel ?: "App storage",
                style = MaterialTheme.typography.titleMedium,
                color = AllFun.colors.textPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (picked) {
                    "AllFun creates a folder named AllFun inside it, with Manga, Books and " +
                        "Movies inside that."
                } else {
                    "Private to AllFun. Removed with the app, and needs no storage permission."
                },
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllFunButton(
                    text = if (picked) "Change folder" else "Choose folder",
                    onClick = onPickFolder,
                    variant = AllFunButtonVariant.SECONDARY
                )
                if (picked) {
                    AllFunButton(
                        text = "Use app storage",
                        onClick = onAppStorage,
                        variant = AllFunButtonVariant.TEXT
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToggleRow(
            title = "Download over Wi-Fi only",
            subtitle = "Mobile data is never used for a queued chapter or film.",
            checked = settings.wifiOnlyDownloads,
            onChange = onWifiOnly
        )
        ToggleRow(
            title = "Tell me when a download finishes",
            subtitle = "One quiet line, so a long queue does not need the screen open.",
            checked = settings.notifyDownloads,
            onChange = onNotify
        )
    }
}

@Composable
private fun ReadyStep(settings: Settings) {
    Column {
        StepHeading(
            title = "You're set.",
            body = "The shelf is empty until you add a source. Extensions live under " +
                "Settings → Extensions, and the Library fills up as you read and download."
        )
        Spacer(Modifier.height(22.dp))
        SummaryRow(
            label = "Theme",
            value = when (settings.themeMode) {
                ThemeMode.SYSTEM -> "System"
                ThemeMode.DARK -> "Dark"
                ThemeMode.LIGHT -> "Light"
            } + " · ${settings.tone.label} · ${settings.accent.label}"
        )
        SummaryRow(
            label = "Downloads",
            value = settings.downloadTreeLabel ?: "App storage"
        )
        SummaryRow(
            label = "Network",
            value = if (settings.wifiOnlyDownloads) "Wi-Fi only" else "Any connection"
        )
        SummaryRow(
            label = "Finished downloads",
            value = if (settings.notifyDownloads) "Notify me" else "Silent"
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "AllFun has no account, no cloud and no analytics. Everything you save " +
                "stays on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = AllFun.colors.textSecondary
        )
    }
}

@Composable
private fun StepHeading(title: String, body: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = AllFun.colors.textPrimary
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = body,
        style = MaterialTheme.typography.bodyLarge,
        color = AllFun.colors.textSecondary
    )
}

@Composable
private fun StepLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = AllFun.colors.textPrimary
    )
    Spacer(Modifier.height(6.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            AllFunChip(
                label = label(option),
                selected = option == selected,
                onClick = { onSelect(option) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentSwatches(selected: AccentPalette, onSelect: (AccentPalette) -> Unit) {
    val dark = AllFun.colors.isDark
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentPalette.entries.forEach { palette ->
            val color = app.allfun.ui.theme.accentFamily(palette.name, dark).accent
            val isSelected = palette == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clickable(role = Role.RadioButton) { onSelect(palette) }
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) {
                                AllFun.colors.textPrimary
                            } else {
                                AllFun.colors.hairline
                            },
                            shape = CircleShape
                        )
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = palette.label,
                    style = AllFunType.mono,
                    color = if (isSelected) {
                        AllFun.colors.accent
                    } else {
                        AllFun.colors.textTertiary
                    }
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = AllFun.colors.textPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AllFun.colors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = AllFunType.mono,
            color = AllFun.colors.textPrimary,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun StepRules(current: SetupStep) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SetupStep.entries.forEach { step ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(2.dp)
                    .background(
                        if (step.ordinal <= current.ordinal) AllFun.colors.accent
                        else AllFun.colors.hairline
                    )
            )
        }
    }
}
