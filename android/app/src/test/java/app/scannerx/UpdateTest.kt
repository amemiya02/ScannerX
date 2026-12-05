package app.scannerx

import app.scannerx.update.Release
import app.scannerx.update.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {
    @Test
    fun comparesVersionsNumerically() {
        assertTrue(Versions.isNewer("0.10.0", "0.9.1"))
        assertTrue(Versions.isNewer("v0.1.1", "0.1.0"))
        assertTrue(Versions.isNewer("1.0", "0.99.99"))
        assertTrue(Versions.isNewer("0.1.0.1", "0.1.0"))
        assertFalse(Versions.isNewer("0.1.0", "0.1.0"))
        assertFalse(Versions.isNewer("0.1", "0.1.0"))
        assertFalse(Versions.isNewer("0.0.9", "0.1.0"))
        assertFalse(Versions.isNewer("0.2", "0.10"))
        assertEquals(0, Versions.compare("V1.2.0", "1.2"))
        assertEquals(0, Versions.compare("1.2.0-beta", "1.2.0"))
        assertFalse(Versions.isNewer("garbage", "0.1.0"))
    }

    @Test
    fun parsesRelease() {
        val release = Release.parse(
            """
            {"tag_name":"v0.2.0","body":"Line one\r\nLine two\n","assets":[
              {"name":"ScannerX-0.2.0.ipa","size":5,"browser_download_url":"https://example.com/a.ipa"},
              {"name":"ScannerX-0.2.0.apk","size":31400000,"browser_download_url":"https://example.com/a.apk"}]}
            """,
        )
        assertEquals("0.2.0", release.version)
        assertEquals("Line one\r\nLine two", release.notes)
        assertEquals("https://example.com/a.apk", release.apkUrl)
        assertEquals("ScannerX-0.2.0.apk", release.apkName)
        assertEquals(31_400_000L, release.apkSize)
    }

    @Test
    fun parsesReleaseWithoutApkOrNotes() {
        val release = Release.parse("""{"tag_name":"0.3.0","body":null,"assets":[{"name":"notes.txt","browser_download_url":"https://example.com/n"}]}""")
        assertEquals("0.3.0", release.version)
        assertEquals("", release.notes)
        assertNull(release.apkUrl)
        assertNull(Release.parse("""{"tag_name":"v1"}""").apkUrl)
    }

    @Test
    fun rejectsInsecureDownloadAndMalformedJson() {
        assertNull(Release.parse("""{"tag_name":"v1","assets":[{"name":"a.apk","browser_download_url":"http://example.com/a.apk"}]}""").apkUrl)
        assertThrows(Exception::class.java) { Release.parse("""{"message":"Not Found"}""") }
        assertThrows(Exception::class.java) { Release.parse("<html>") }
    }
}
