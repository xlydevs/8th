package com.xly.u_8th

import com.xly.u_8th.ui.components.cleanNotes
import com.xly.u_8th.update.AppUpdater
import com.xly.u_8th.update.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {
    @Test fun newerVersions() {
        assertTrue(Versions.isNewer("1.0.2", "1.0.1"))
        assertTrue(Versions.isNewer("v1.1", "1.0.9"))
        assertTrue(Versions.isNewer("1.10.0", "1.9.0"))
        assertTrue(Versions.isNewer("2.0.0", "1.99.99"))
    }

    @Test fun sameOrOlderVersions() {
        assertFalse(Versions.isNewer("1.0.1", "1.0.1"))
        assertFalse(Versions.isNewer("1.0", "1.0.0"))
        assertFalse(Versions.isNewer("1.0.0", "1.0.1"))
        assertFalse(Versions.isNewer("1.0.1-beta", "1.0.1"))
    }

    @Test fun parsesRelease() {
        val json = """
            {"tag_name":"v1.2.0","body":"Notes","draft":false,"prerelease":false,
             "assets":[{"name":"other.zip","browser_download_url":"https://x/other.zip"},
                       {"name":"8th.apk","browser_download_url":"https://x/8th.apk"}]}
        """
        val info = AppUpdater.parseRelease(json)!!
        assertEquals("1.2.0", info.version)
        assertEquals("https://x/8th.apk", info.apkUrl)
        assertEquals("Notes", info.notes)
    }

    @Test fun ignoresReleaseWithoutApkOrPrerelease() {
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v2.0.0","assets":[]}"""))
        assertNull(
            AppUpdater.parseRelease(
                """{"tag_name":"v2.0.0","prerelease":true,"assets":[{"name":"8th.apk","browser_download_url":"u"}]}""",
            ),
        )
    }

    @Test fun cleansGeneratedNotes() {
        val body = "## What's Changed\n* Add queue by @xlydevs in https://github.com/xlydevs/8th/pull/3\n\n" +
            "**Full Changelog**: https://github.com/xlydevs/8th/compare/v1.0.0...v1.0.1"
        assertEquals("What's Changed\n• Add queue", cleanNotes(body))
    }

    @Test fun cleanNotesJoinsWrappedChangelogBullets() {
        val body = "### Fixed\n\n- Lock screen showed `16:9` covers\n  with side bands.\n- Menu flicker.\n"
        assertEquals("Fixed\n• Lock screen showed 16:9 covers with side bands.\n• Menu flicker.", cleanNotes(body))
    }
}
