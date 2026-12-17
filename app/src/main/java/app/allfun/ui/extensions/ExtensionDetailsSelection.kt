package app.allfun.ui.extensions

/**
 * The installed record behind the extension details sheet.
 *
 * A sheet opened from a Discover row knows the repository entry's key rather than an
 * installed key, and the two only match once the extension is on the device. Looking up
 * both keys keeps the sheet honest for an extension that is already installed and for one
 * that finishes installing while the sheet is open, instead of leaving an Install button
 * on screen next to the Installed row behind it.
 */
fun detailInstalledExtension(
    installed: List<InstalledExtension>,
    installedKey: String?,
    entryKey: String?
): InstalledExtension? {
    if (installedKey != null) {
        installed.firstOrNull { it.key == installedKey }?.let { return it }
    }
    if (entryKey == null) return null
    return installed.firstOrNull { it.key == entryKey }
}
