package app.improvedtv

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Le mot de passe chiffré ne doit jamais partir dans une sauvegarde Android (spec 1c, contraintes). */
class BackupRulesTest {
    private fun rules(name: String) = File("src/main/res/xml/$name").readText()

    @Test
    fun secretsExcludedFromEveryBackup() {
        val secrets = """<exclude domain="sharedpref" path="secrets.xml" />"""
        assertTrue(secrets in rules("backup_rules.xml"))
        val extraction = rules("data_extraction_rules.xml")
        assertTrue(extraction.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>").contains(secrets))
        assertTrue(extraction.substringAfter("<device-transfer>").substringBefore("</device-transfer>").contains(secrets))
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("""android:fullBackupContent="@xml/backup_rules"""" in manifest)
        assertTrue("""android:dataExtractionRules="@xml/data_extraction_rules"""" in manifest)
    }
}
