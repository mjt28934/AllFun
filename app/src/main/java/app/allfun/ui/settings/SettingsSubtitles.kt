package app.allfun.ui.settings

import app.allfun.data.settings.Settings

/**
 * The Playback row's one-line summary on the Settings hub. The fit option's chip label is
 * already "Fit", so the summary uses its longer wording instead of printing "Fit Fit".
 */
fun playbackSubtitle(settings: Settings): String =
    "Speed ${settings.playbackSpeed.label} · ${settings.videoFit.summary} · " +
        "Skip ${settings.seekStep.seconds}s"
