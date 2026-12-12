package com.earlln.piano.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {

    private val apk = ReleaseAsset("EarllnPiano-1.4.0.apk", "https://example.com/a.apk", 45_542_848)

    @Test fun `versions compare number by number`() {
        assertTrue(AppVersion.parse("1.10.0")!! > AppVersion.parse("1.9.0")!!)
        assertTrue(AppVersion.parse("v1.4.0")!! > AppVersion.parse("1.3.9")!!)
        assertEquals(0, AppVersion.parse("1.3")!!.compareTo(AppVersion.parse("1.3.0")!!))
        assertEquals("1.3.0", AppVersion.parse("1.3.0-debug").toString())
    }

    @Test fun `text that is not a version is refused`() {
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("latest"))
        assertNull(AppVersion.parse("1..2"))
        assertNull(AppVersion.parse("v"))
    }

    @Test fun `a newer release with an apk is offered`() {
        val release = UpdateCheck.pick("1.3.0", "v1.4.0", false, false, " 새 기능 \n", listOf(apk))
        assertNotNull(release)
        assertEquals("1.4.0", release!!.version.toString())
        assertEquals(apk, release.apk)
        assertEquals("새 기능", release.notes)
    }

    @Test fun `the same or an older release is not offered`() {
        assertNull(UpdateCheck.pick("1.4.0", "v1.4.0", false, false, "", listOf(apk)))
        assertNull(UpdateCheck.pick("1.4.0", "v1.3.0", false, false, "", listOf(apk)))
    }

    @Test fun `drafts, pre-releases and releases without an apk are not offered`() {
        assertNull(UpdateCheck.pick("1.3.0", "v1.4.0", true, false, "", listOf(apk)))
        assertNull(UpdateCheck.pick("1.3.0", "v1.4.0", false, true, "", listOf(apk)))
        assertNull(UpdateCheck.pick("1.3.0", "v1.4.0", false, false, "", emptyList()))
        val zip = ReleaseAsset("source.zip", "https://example.com/s.zip", 10)
        assertNull(UpdateCheck.pick("1.3.0", "v1.4.0", false, false, "", listOf(zip)))
    }

    @Test fun `the app's own apk is preferred over another one`() {
        val other = ReleaseAsset("tools.apk", "https://example.com/t.apk", 10)
        val release = UpdateCheck.pick("1.3.0", "v1.4.0", false, false, "", listOf(other, apk))
        assertEquals(apk, release!!.apk)
    }

    @Test fun `a launch checks again only after the interval`() {
        val hour = 60L * 60 * 1000
        assertTrue(UpdateCheck.isDue(nowMs = 10 * hour, lastCheckMs = 0))
        assertFalse(UpdateCheck.isDue(nowMs = 10 * hour, lastCheckMs = 9 * hour))
        assertTrue(UpdateCheck.isDue(nowMs = 16 * hour, lastCheckMs = 9 * hour))
        assertTrue(UpdateCheck.isDue(nowMs = 8 * hour, lastCheckMs = 9 * hour))
    }

    @Test fun `later keeps the same version quiet for a day, not a newer one`() {
        val hour = 60L * 60 * 1000
        assertFalse(UpdateCheck.shouldPrompt("v1.4.0", "v1.4.0", snoozedAtMs = 0, nowMs = 5 * hour))
        assertTrue(UpdateCheck.shouldPrompt("v1.4.0", "v1.4.0", snoozedAtMs = 0, nowMs = 25 * hour))
        assertTrue(UpdateCheck.shouldPrompt("v1.5.0", "v1.4.0", snoozedAtMs = 0, nowMs = 5 * hour))
        assertTrue(UpdateCheck.shouldPrompt("v1.4.0", null, snoozedAtMs = 0, nowMs = 5 * hour))
    }

    @Test fun `sizes read in megabytes`() {
        assertEquals("43MB", UpdateCheck.sizeLabel(45_542_848))
        assertEquals("4.8MB", UpdateCheck.sizeLabel(5_000_000))
    }
}
