package app.allfun.ui.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The details sheet is opened from either an installed row or a Discover entry, and the
 * two keys only agree after an install finishes. These cases pin the lookup that keeps the
 * sheet from offering "Install" for an extension that is already on the device.
 */
class ExtensionDetailsSelectionTest {

    private fun extension(key: String) = InstalledExtension(
        key = key,
        kind = ExtensionKind.MANGA,
        name = "Test $key",
        version = "1.0"
    )

    @Test
    fun installedKeyFindsItsOwnRecord() {
        val row = extension("manga:app.allfun.testsrc")
        assertEquals(
            row,
            detailInstalledExtension(listOf(row), "manga:app.allfun.testsrc", null)
        )
    }

    @Test
    fun discoverEntryFindsTheInstalledRecordItBecame() {
        val row = extension("manga:app.allfun.testsrc")
        assertEquals(
            row,
            detailInstalledExtension(listOf(row), null, "manga:app.allfun.testsrc")
        )
    }

    @Test
    fun installedKeyWinsWhenBothKeysArePresent() {
        val installed = extension("manga:installed")
        val entry = extension("manga:entry")
        assertEquals(
            installed,
            detailInstalledExtension(listOf(entry, installed), "manga:installed", "manga:entry")
        )
    }

    @Test
    fun discoverEntryThatIsNotInstalledHasNoRecord() {
        val other = extension("manga:other")
        assertNull(detailInstalledExtension(listOf(other), null, "manga:app.allfun.testsrc"))
        assertNull(detailInstalledExtension(emptyList(), "manga:gone", null))
        assertNull(detailInstalledExtension(listOf(other), null, null))
    }
}
