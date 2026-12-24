package com.shayor.meridian

import com.shayor.meridian.data.Note
import com.shayor.meridian.data.Releases
import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    @Test fun `knows which version is newer`() {
        assertTrue(Releases.newer("1.0.2", "1.0.1"))
        assertTrue(Releases.newer("1.10.0", "1.9.9"))
        assertTrue(Releases.newer("2", "1.9.9"))
        assertTrue(Releases.newer("1.1.0", "1.1.0-beta1"))
        assertFalse(Releases.newer("1.1.0-beta1", "1.1.0"))
        assertFalse(Releases.newer("1.0.1", "1.0.1"))
        assertFalse(Releases.newer("1.0", "1.0.0"))
        assertFalse(Releases.newer("1.0.0", "1.0.1"))
    }

    @Test fun `reads a release and picks the app among its files`() {
        val found = Releases.read(
            """{"tag_name":"1.0.2","body":"Better.\n\n- One","assets":[{"name":"SHA256SUMS.txt","size":85,"browser_download_url":"https://x/s"},
            {"name":"meridian-1.0.2.apk","size":2812044,"digest":"sha256:3B3E","browser_download_url":"https://x/a.apk"}]}""",
        )!!
        assertEquals("1.0.2", found.version)
        assertEquals("https://x/a.apk", found.url)
        assertEquals(2812044L, found.size)
        assertEquals("3b3e", found.digest)
        assertEquals(2, found.notes.size)
    }

    @Test fun `ignores a release without an app or with a strange name`() {
        assertNull(Releases.read("""{"tag_name":"1.0.2","body":null,"assets":[]}"""))
        assertNull(Releases.read("""{"tag_name":"../1","assets":[{"name":"a.apk","browser_download_url":"https://x/a.apk"}]}"""))
        val bare = Releases.read("""{"tag_name":"v1.0.2","body":null,"assets":[{"name":"a.apk","browser_download_url":"https://x/a.apk"}]}""")!!
        assertEquals("1.0.2", bare.version)
        assertTrue(bare.notes.isEmpty())
        assertNull(bare.digest)
    }

    @Test fun `turns the notes into plain lines`() {
        val notes = Releases.notes("## What's new\r\nSofter **colours**\nthroughout.\n\n- A [link](https://x.com) and `code`\n  that goes on\n* Two\n1. Three\n\n**Full Changelog**: https://github.com/x")
        assertEquals(
            listOf(
                Note("What's new", Note.Kind.Heading), Note("Softer colours throughout.", Note.Kind.Text),
                Note("A link and code that goes on", Note.Kind.Point), Note("Two", Note.Kind.Point), Note("Three", Note.Kind.Point),
            ),
            notes,
        )
    }
}
