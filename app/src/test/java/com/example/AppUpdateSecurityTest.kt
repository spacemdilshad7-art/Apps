package com.example

import com.example.update.UpdateCheckResult
import com.example.update.UpdateManifestParser
import com.example.update.UpdateUrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateSecurityTest {

    private val expectedPkg = "com.aistudio.expensemanager.vktrnq"
    private val validSha256 = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
    private val validCert = "11223344556677889900aabbccddeeff11223344556677889900aabbccddeeff"

    @Test
    fun validatorAllowsTrustedHttpsAndBlocksUnsafeUrls() {
        val allowed = UpdateUrlValidator.buildEffectiveTrustedHosts(
            manifestUrl = "https://updates.expenseapp.in/version.json",
            configuredHostsRaw = "cdn.expenseapp.in"
        )
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://updates.expenseapp.in/app-v2.apk", allowed).isSuccess)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://cdn.expenseapp.in/app-v2.apk", allowed).isSuccess)

        // Plain HTTP blocked
        assertTrue(UpdateUrlValidator.validateHttpsUrl("http://updates.expenseapp.in/app-v2.apk", allowed).isFailure)
        // Untrusted host blocked
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://evil.example.org/app-v2.apk", allowed).isFailure)
        // Embedded credentials blocked
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://user:pass@updates.expenseapp.in/app.apk", allowed).isFailure)
        // Loopback, private, link-local metadata blocked
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://127.0.0.1/version.json").isFailure)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://localhost./version.json").isFailure)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://169.254.169.254/latest/meta-data").isFailure)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://10.0.0.5/version.json").isFailure)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://192.168.1.10/version.json").isFailure)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://[::1]/version.json").isFailure)
    }

    @Test
    fun manifestParserAcceptsValidReleaseAndDetectsUpdate() {
        val json = """
            {
              "packageName": "$expectedPkg",
              "versionCode": 2,
              "versionName": "1.1",
              "apkUrl": "https://updates.expenseapp.in/releases/v1.1.apk",
              "downloadPageUrl": "https://updates.expenseapp.in/downloads",
              "sha256": "$validSha256",
              "signingCertSha256": "$validCert",
              "sizeBytes": 45000000,
              "releaseDate": "2026-12-30",
              "changelog": "Improved charts",
              "changelogHi": "बेहतर चार्ट"
            }
        """.trimIndent()

        val hosts = setOf("updates.expenseapp.in")
        val parsed = UpdateManifestParser.parseAndValidate(json, expectedPkg, hosts)
        assertTrue(parsed.isSuccess)
        val manifest = parsed.getOrThrow()

        val newerCheck = UpdateManifestParser.evaluateUpdate(manifest, installedVersionCode = 1L)
        assertTrue(newerCheck is UpdateCheckResult.UpdateAvailable)
        assertEquals("1.1", (newerCheck as UpdateCheckResult.UpdateAvailable).manifest.versionName)

        val sameCheck = UpdateManifestParser.evaluateUpdate(manifest, installedVersionCode = 2L)
        assertTrue(sameCheck is UpdateCheckResult.UpToDate)

        val higherInstalledCheck = UpdateManifestParser.evaluateUpdate(manifest, installedVersionCode = 3L)
        assertTrue(higherInstalledCheck is UpdateCheckResult.UpToDate)
    }

    @Test
    fun manifestParserRejectsWrongPackageMissingChecksumOrUntrustedApkHost() {
        val hosts = setOf("updates.expenseapp.in")

        // Wrong package name
        val wrongPkgJson = """
            {
              "packageName": "com.other.app",
              "versionCode": 2,
              "versionName": "1.1",
              "apkUrl": "https://updates.expenseapp.in/app.apk",
              "sha256": "$validSha256"
            }
        """.trimIndent()
        assertTrue(UpdateManifestParser.parseAndValidate(wrongPkgJson, expectedPkg, hosts).isFailure)

        // Missing SHA-256 on direct APK URL
        val missingHashJson = """
            {
              "packageName": "$expectedPkg",
              "versionCode": 2,
              "versionName": "1.1",
              "apkUrl": "https://updates.expenseapp.in/app.apk"
            }
        """.trimIndent()
        assertTrue(UpdateManifestParser.parseAndValidate(missingHashJson, expectedPkg, hosts).isFailure)

        // Untrusted APK download host
        val untrustedApkJson = """
            {
              "packageName": "$expectedPkg",
              "versionCode": 2,
              "versionName": "1.1",
              "apkUrl": "https://attacker.net/app.apk",
              "sha256": "$validSha256"
            }
        """.trimIndent()
        assertTrue(UpdateManifestParser.parseAndValidate(untrustedApkJson, expectedPkg, hosts).isFailure)
    }

    @Test
    fun hexComparisonNormalizesColonSeparatorsAndRejectsMismatch() {
        val colonCert = validCert.uppercase().chunked(2).joinToString(":")
        assertTrue(UpdateUrlValidator.constantTimeEqualsHex(validCert, colonCert))
        assertFalse(UpdateUrlValidator.constantTimeEqualsHex(validCert, validSha256))
        assertTrue(UpdateUrlValidator.isValidSha256Hex(colonCert))
        assertFalse(UpdateUrlValidator.isValidSha256Hex("not-a-hash"))
    }

    @Test
    fun googleDriveLinksConvertToDirectDownloadAndRejectFolders() {
        val fileId = "1AbCdEfGhIjKlMnOpQrStUvWxYz123456"
        val viewUrl = "https://drive.google.com/file/d/$fileId/view?usp=sharing"
        val openUrl = "https://drive.google.com/open?id=$fileId"
        val ucUrl = "https://drive.google.com/uc?export=download&id=$fileId"
        val folderUrl = "https://drive.google.com/drive/folders/1FolderAbCdEfGhIjKlMnOp"

        val expectedDirect = "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
        assertEquals(fileId, com.example.update.GoogleDriveUrlHelper.extractFileId(viewUrl))
        assertEquals(fileId, com.example.update.GoogleDriveUrlHelper.extractFileId(openUrl))
        assertEquals(fileId, com.example.update.GoogleDriveUrlHelper.extractFileId(ucUrl))
        assertEquals(expectedDirect, com.example.update.GoogleDriveUrlHelper.toDirectDownloadUrl(viewUrl))
        assertEquals("https://drive.google.com/file/d/$fileId/view", com.example.update.GoogleDriveUrlHelper.toBrowserViewUrl(ucUrl))

        assertTrue(com.example.update.GoogleDriveUrlHelper.isDriveFolderUrl(folderUrl))
        assertEquals(null, com.example.update.GoogleDriveUrlHelper.extractFileId(folderUrl))
        assertFalse(com.example.update.GoogleDriveUrlHelper.isGoogleDriveUrl("https://evil.example.com/file/d/$fileId/view"))
    }

    @Test
    fun googleDriveManifestNormalizesShareLinkAndParsesConfirmHtml() {
        val fileId = "1AbCdEfGhIjKlMnOpQrStUvWxYz123456"
        val driveJson = """
            {
              "packageName": "$expectedPkg",
              "versionCode": 2,
              "versionName": "1.1",
              "apkUrl": "https://drive.google.com/file/d/$fileId/view?usp=sharing",
              "sha256": "$validSha256",
              "signingCertSha256": "$validCert"
            }
        """.trimIndent()

        val hosts = UpdateUrlValidator.buildEffectiveTrustedHosts("https://drive.google.com/file/d/1ManifestId1234567890/view", "")
        val parsed = UpdateManifestParser.parseAndValidate(driveJson, expectedPkg, hosts)
        assertTrue(parsed.isSuccess)
        val manifest = parsed.getOrThrow()
        assertEquals(
            "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t",
            manifest.apkUrl
        )
        assertEquals("https://drive.google.com/file/d/$fileId/view", manifest.downloadPageUrl)

        val confirmHtml = """
            <html><body>
            <form id="download-form" action="https://drive.usercontent.google.com/download" method="get">
              <input type="hidden" name="id" value="$fileId">
              <input type="hidden" name="export" value="download">
              <input type="hidden" name="confirm" value="t">
              <input type="hidden" name="uuid" value="abc-123-def">
            </form>
            </body></html>
        """.trimIndent()
        val confirmUrl = com.example.update.GoogleDriveUrlHelper.extractConfirmDownloadUrlFromHtml(confirmHtml, fileId)
        assertEquals(
            "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t&uuid=abc-123-def",
            confirmUrl
        )

        // Malicious non-Google action must be rejected
        val evilHtml = """
            <form action="https://evil.example.org/steal" method="get">
              <input type="hidden" name="id" value="$fileId">
            </form>
        """.trimIndent()
        assertEquals(null, com.example.update.GoogleDriveUrlHelper.extractConfirmDownloadUrlFromHtml(evilHtml, fileId))
    }

    @Test
    fun directGoogleDriveApkFormatAndHrefVirusScanConfirmWork() {
        val fileId = "1DirectApkIdAbCdEfGhIjKlMnOpQrSt"
        val shareUrl = "https://drive.google.com/file/d/$fileId/view?usp=sharing"
        val ucUrl = com.example.update.GoogleDriveUrlHelper.toUcDownloadUrl(shareUrl)
        assertEquals("https://drive.google.com/uc?export=download&id=$fileId", ucUrl)

        assertTrue(com.example.update.GoogleDriveUrlHelper.isValidDirectApkDownloadUrl(ucUrl))
        assertTrue(com.example.update.GoogleDriveUrlHelper.isValidDirectApkDownloadUrl(shareUrl))
        assertFalse(com.example.update.GoogleDriveUrlHelper.isValidDirectApkDownloadUrl("https://drive.google.com/drive/folders/1FolderAbCdEfGhIjKlMnOp"))
        assertFalse(com.example.update.GoogleDriveUrlHelper.isValidDirectApkDownloadUrl("http://drive.google.com/uc?export=download&id=$fileId"))

        // Older Drive href confirm link format
        val hrefHtml = """
            <html><body>
            <a id="uc-download-link" href="https://drive.google.com/uc?export=download&amp;confirm=t9ab&amp;id=$fileId">Download anyway</a>
            </body></html>
        """.trimIndent()
        val parsedHref = com.example.update.GoogleDriveUrlHelper.extractConfirmDownloadUrlFromHtml(hrefHtml, fileId)
        assertEquals("https://drive.google.com/uc?export=download&confirm=t9ab&id=$fileId", parsedHref)

        // Malicious href confirm must be rejected
        val evilHrefHtml = """<a href="https://evil.example.com/uc?export=download&confirm=t&id=$fileId">Download</a>"""
        assertEquals(null, com.example.update.GoogleDriveUrlHelper.extractConfirmDownloadUrlFromHtml(evilHrefHtml, fileId))
    }
}
