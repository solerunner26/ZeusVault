package com.zeusvault.core

import com.zeusvault.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading GitHub's "latest release" answer and comparing versions. */
class UpdaterTest {
    private val sha = "a".repeat(64)

    private fun release(tag: String = "v1.2.1", assets: String = """[{"name":"ZeusVault-1.2.1.apk","size":12900000,"browser_download_url":"https://github.com/solerunner26/ZeusVault-releases/releases/download/v1.2.1/ZeusVault-1.2.1.apk","digest":"sha256:$sha"}]""", extra: String = "") =
        """{"tag_name":"$tag","name":"Zeus Vault 1.2.1","draft":false,"prerelease":false,"html_url":"https://github.com/solerunner26/ZeusVault-releases/releases/tag/$tag","body":"Fixes\n- Faster import"$extra,"assets":$assets}"""

    @Test fun versionsCompareNumberByNumber() {
        assertTrue(Updater.isNewer("1.2.1", "1.2.0"))
        assertTrue(Updater.isNewer("v1.10.0", "1.9.9"))
        assertTrue(Updater.isNewer("2.0", "1.99.99"))
        assertFalse(Updater.isNewer("1.2.0", "1.2.0"))
        assertFalse(Updater.isNewer("1.2", "1.2.0"))
        assertFalse(Updater.isNewer("1.1.9", "1.2.0"))
        assertFalse(Updater.isNewer("1.2.0-beta", "1.2.0"))
    }

    @Test fun readsTheApkTheVersionAndTheChecksum() {
        val r = Updater.parse(release())!!
        assertEquals("1.2.1", r.version)
        assertEquals(12_900_000L, r.apkSize)
        assertTrue(r.apkUrl.endsWith("ZeusVault-1.2.1.apk"))
        assertEquals(sha, r.sha256)
        assertTrue(r.notes.startsWith("Fixes"))
    }

    @Test fun checksumCanComeFromTheNotes() {
        val noDigest = """[{"name":"ZeusVault-1.2.1.apk","size":1,"browser_download_url":"https://github.com/x/y/z.apk"}]"""
        val r = Updater.parse(release(assets = noDigest).replace("Faster import", "Faster import\\nSHA-256: ${"B".repeat(64)}"))!!
        assertEquals("b".repeat(64), r.sha256)
    }

    @Test fun refusesDraftsPrereleasesAndOddAnswers() {
        assertNull(Updater.parse(release().replace("\"draft\":false", "\"draft\":true")))
        assertNull(Updater.parse(release().replace("\"prerelease\":false", "\"prerelease\":true")))
        assertNull(Updater.parse(release(assets = """[{"name":"notes.txt","browser_download_url":"https://github.com/x"}]""")))
        assertNull(Updater.parse(release(assets = """[{"name":"z.apk","browser_download_url":"http://github.com/x/z.apk"}]""")))
        assertNull(Updater.parse("""{"message":"Not Found"}"""))
        assertNull(Updater.parse("not json"))
    }
}
