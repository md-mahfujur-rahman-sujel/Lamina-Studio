package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopBundledLibraryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `every bundled theme package passes desktop validation and installs only once`() {
        val library = ThemePackageLibrary(temp.newFolder("themes"))
        val dataDir = temp.newFolder("data")

        // With no bundled resources (library not generated yet) this is a harmless no-op.
        val first = DesktopBundledLibrary.seedIfNeeded(library, dataDir)

        assertTrue("Bundled packages failed to install: ${first.failed}", first.failed.isEmpty())
        assertEquals(first.installed, library.listInstalled().size)

        val second = DesktopBundledLibrary.seedIfNeeded(library, dataDir)
        assertEquals(0, second.installed)
        assertEquals(first.installed, library.listInstalled().size)
    }
}
