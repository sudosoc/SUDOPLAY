package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.data.Updates
import com.sudosoc.sudoplay.playback.NotifButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateTest {
    private val body = "### New\n- A **new** page\n- See [the site](https://example.com)\n\n### Fixed\n- A crash\n\n### جديد\n- صفحة جديدة في SUDOPLAY\n### اتصلح\n- مشكلة\n### Notes\n- not shown\n**Full Changelog**: x"

    @Test fun notesAreSortedAndFollowTheLanguage() {
        val en = Updates.parseNotes(body, false)
        assertEquals(listOf("A new page", "See the site"), en.fresh); assertEquals(listOf("A crash"), en.fixed)
        val ar = Updates.parseNotes(body, true)
        assertEquals(listOf("صفحة جديدة في SUDOPLAY"), ar.fresh); assertEquals(listOf("مشكلة"), ar.fixed)
        // no Arabic written: the English notes rather than nothing
        assertEquals(listOf("Only"), Updates.parseNotes("- Only", true).fresh)
    }

    @Test fun aReleaseNeedsItsApk() {
        val ok = """{"tag_name":"v1.2.0","body":null,"assets":[{"name":"SUDOPLAY-1.2.0.apk","size":42,"browser_download_url":"https://elsewhere.example/x.apk"}]}"""
        val r = Updates.fromJson(ok)!!
        assertEquals("1.2.0", r.version); assertEquals(42L, r.size); assertEquals("", r.notes)
        assertEquals("https://github.com/sudosoc/SUDOPLAY/releases/download/v1.2.0/SUDOPLAY-1.2.0.apk", r.apkUrl)
        assertNull(Updates.fromJson("""{"tag_name":"v1.2.0","assets":[]}"""))
        assertNull(Updates.fromJson("""{"tag_name":"v1.2.0","draft":true,"assets":[{"name":"SUDOPLAY-1.2.0.apk"}]}"""))
        assertNull(Updates.fromJson("""{"tag_name":"../x","assets":[{"name":"SUDOPLAY-../x.apk"}]}"""))
    }

    @Test fun notificationButtonsAreNeverDoubled() {
        assertEquals(listOf(NotifButton.Favorite, NotifButton.Shuffle), NotifButton.chosen(null, null))
        assertEquals(listOf(NotifButton.Repeat), NotifButton.chosen("repeat", "repeat"))
        assertEquals(emptyList<NotifButton>(), NotifButton.chosen("none", "none"))
    }
}
