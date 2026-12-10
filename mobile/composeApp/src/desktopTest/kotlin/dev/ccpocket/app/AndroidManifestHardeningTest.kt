package dev.ccpocket.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Security review S2 (H2, M8): the Android manifest must not allow backups or blanket cleartext traffic. */
class AndroidManifestHardeningTest {
    private val manifestFile = listOf("../androidApp/src/main/AndroidManifest.xml", "mobile/androidApp/src/main/AndroidManifest.xml")
        .map(::File).first { it.exists() }
    private val manifest = manifestFile.readText()
    private val res = File(manifestFile.parentFile, "res/xml")

    @Test fun backupIsOffAndRulesExcludeEverything() {
        assertTrue("android:allowBackup=\"false\"" in manifest)
        assertTrue("@xml/data_extraction_rules" in manifest && "@xml/backup_rules" in manifest)
        for (f in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val t = File(res, f).readText()
            assertTrue("domain=\"sharedpref\"" in t, "$f must exclude shared preferences")
        }
    }

    @Test fun noBlanketCleartextTraffic() {
        assertFalse("usesCleartextTraffic=\"true\"" in manifest)
        assertTrue("@xml/network_security_config" in manifest)
        val nsc = File(res, "network_security_config.xml").readText()
        assertTrue("cleartextTrafficPermitted=\"false\"" in nsc)
        assertFalse("cleartextTrafficPermitted=\"true\"" in nsc)
    }
}
