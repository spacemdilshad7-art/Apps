package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object AppUpdateManager {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun getInstalledAppInfo(context: Context): InstalledAppInfo {
        val pm = context.packageManager
        val pkgName = context.packageName
        val info = getInstalledPackageInfoWithSignatures(pm, pkgName)
        val versionName = info?.versionName.orEmpty().ifBlank { "1.0" }
        val versionCode = info?.let(::extractVersionCode) ?: 1L
        val certs = info?.let(::extractSigningCertSha256Set).orEmpty()
        return InstalledAppInfo(
            packageName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            signingCertSha256List = certs
        )
    }

    fun getUpdatesDir(context: Context): File {
        val dir = File(context.filesDir, AppUpdateConstants.UPDATES_SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun resolveSafeUpdateFile(context: Context, fileName: String): File {
        val dir = getUpdatesDir(context).canonicalFile
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val candidate = File(dir, safeName).canonicalFile
        val prefix = dir.path + File.separator
        require(candidate.path.startsWith(prefix)) { "Invalid update file path" }
        return candidate
    }

    fun clearDownloadedApks(context: Context) {
        runCatching {
            val dir = getUpdatesDir(context)
            dir.listFiles()?.forEach { file ->
                if (file.isFile && (file.name.endsWith(".apk") || file.name.endsWith(".part"))) {
                    file.delete()
                }
            }
        }
    }

    suspend fun checkForUpdates(
        context: Context,
        manifestUrl: String,
        trustedHostsRaw: String
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.isEmpty()) {
            return@withContext UpdateCheckResult.NotConfigured
        }

        val isDrive = GoogleDriveUrlHelper.isGoogleDriveUrl(cleanUrl)
        val effectiveUrl = if (isDrive) {
            if (GoogleDriveUrlHelper.isDriveFolderUrl(cleanUrl)) {
                return@withContext UpdateCheckResult.Error(
                    messageEn = "You pasted a Google Drive folder link. Paste the version.json file share link here, and put the folder link under Download Page.",
                    messageHi = "आपने Google Drive फ़ोल्डर लिंक डाला है। यहाँ version.json फ़ाइल का लिंक डालें, और फ़ोल्डर लिंक 'डाउनलोड पेज' में डालें।"
                )
            }
            GoogleDriveUrlHelper.toDirectDownloadUrl(cleanUrl)
        } else {
            cleanUrl
        }
        val driveFileId = if (isDrive) GoogleDriveUrlHelper.extractFileId(cleanUrl) else null

        val allowedHosts = UpdateUrlValidator.buildEffectiveTrustedHosts(effectiveUrl, trustedHostsRaw)
        val initialUri = UpdateUrlValidator.validateHttpsUrl(effectiveUrl, allowedHosts)
            .getOrElse { err ->
                return@withContext UpdateCheckResult.Error(
                    messageEn = err.message ?: "Invalid update server URL.",
                    messageHi = "अमान्य अपडेट सर्वर URL (केवल सुरक्षित HTTPS अनुमति है)।"
                )
            }

        val installed = getInstalledAppInfo(context)
        try {
            executeWithValidatedRedirects(initialUri, allowedHosts, allowDriveConfirm = isDrive, driveFileId = driveFileId) { response ->
                if (!response.isSuccessful) {
                    return@executeWithValidatedRedirects UpdateCheckResult.Error(
                        messageEn = "Update server returned HTTP ${response.code}.",
                        messageHi = "अपडेट सर्वर त्रुटि (HTTP ${response.code})।"
                    )
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val body = response.body ?: return@executeWithValidatedRedirects UpdateCheckResult.Error(
                    messageEn = "Empty response from update server.",
                    messageHi = "अपडेट सर्वर से खाली उत्तर मिला।"
                )
                val declaredLen = body.contentLength()
                if (declaredLen > AppUpdateConstants.MAX_MANIFEST_BYTES) {
                    return@executeWithValidatedRedirects UpdateCheckResult.Error(
                        messageEn = "Update manifest exceeds maximum safe size.",
                        messageHi = "अपडेट जानकारी फ़ाइल बहुत बड़ी है।"
                    )
                }
                val bytes = readBoundedBytes(body.byteStream(), AppUpdateConstants.MAX_MANIFEST_BYTES)
                val jsonText = bytes.toString(Charsets.UTF_8)
                if (isDrive && (contentType.contains("text/html") || jsonText.trimStart().startsWith("<!doctype html", ignoreCase = true) || jsonText.trimStart().startsWith("<html", ignoreCase = true))) {
                    return@executeWithValidatedRedirects UpdateCheckResult.Error(
                        messageEn = "Google Drive returned a web page instead of version.json. Set the file sharing access to 'Anyone with the link (Viewer)'.",
                        messageHi = "Google Drive से version.json नहीं मिला। फ़ाइल की शेयरिंग सेटिंग 'Anyone with the link (Viewer)' करें।"
                    )
                }
                val manifest = UpdateManifestParser.parseAndValidate(
                    jsonBody = jsonText,
                    expectedPackageName = installed.packageName,
                    trustedHosts = allowedHosts
                ).getOrElse { err ->
                    return@executeWithValidatedRedirects UpdateCheckResult.Error(
                        messageEn = err.message ?: "Invalid update metadata.",
                        messageHi = "अपडेट जानकारी सत्यापित नहीं हो सकी।"
                    )
                }
                UpdateManifestParser.evaluateUpdate(manifest, installed.versionCode)
            }
        } catch (e: IOException) {
            UpdateCheckResult.Error(
                messageEn = "Could not reach official update server: ${e.localizedMessage ?: "network error"}",
                messageHi = "आधिकारिक अपडेट सर्वर से कनेक्ट नहीं हो सका। इंटरनेट जांचें।"
            )
        } catch (e: SecurityException) {
            UpdateCheckResult.Error(
                messageEn = e.message ?: "Security check blocked the update request.",
                messageHi = "सुरक्षा जांच ने इस अपडेट अनुरोध को रोक दिया।"
            )
        } catch (e: Exception) {
            UpdateCheckResult.Error(
                messageEn = e.localizedMessage ?: "Update check failed.",
                messageHi = "अपडेट जांच विफल रही।"
            )
        }
    }

    /**
     * Downloads an APK directly from a publicly shared Google Drive link
     * ("Anyone with the link – Viewer") without requiring Google Sign-In, OAuth,
     * or a separate version.json manifest.
     */
    suspend fun downloadDirectApkFromGoogleDrive(
        context: Context,
        directUrl: String,
        trustedHostsRaw: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit,
        isCancelled: () -> Boolean
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        val cleanUrl = directUrl.trim()
        if (cleanUrl.isEmpty()) {
            return@withContext ApkVerificationResult.Failed(
                messageEn = "No public Google Drive APK link is configured yet.",
                messageHi = "अभी कोई पब्लिक Google Drive APK लिंक सेट नहीं है।"
            )
        }
        if (GoogleDriveUrlHelper.isDriveFolderUrl(cleanUrl)) {
            return@withContext ApkVerificationResult.Failed(
                messageEn = "This is a Google Drive folder link. Paste a direct APK file link (uc?export=download&id=FILE_ID or /file/d/FILE_ID/view).",
                messageHi = "यह Google Drive फ़ोल्डर लिंक है। कृपया सीधे APK फ़ाइल का लिंक पेस्ट करें।"
            )
        }
        downloadAndVerifyInternal(
            context = context,
            rawApkUrl = cleanUrl,
            manifestUrl = "",
            trustedHostsRaw = trustedHostsRaw,
            expectedSha256 = "",
            expectedManifestCertSha256 = "",
            expectedSizeBytes = 0L,
            fallbackVersionName = "",
            requireStrictlyNewer = false,
            onProgress = onProgress,
            isCancelled = isCancelled
        )
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        manifest: AppUpdateManifest,
        manifestUrl: String,
        trustedHostsRaw: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit,
        isCancelled: () -> Boolean
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        if (!UpdateUrlValidator.isValidSha256Hex(manifest.sha256)) {
            return@withContext ApkVerificationResult.Failed(
                messageEn = "Missing valid SHA-256 checksum for APK integrity check.",
                messageHi = "APK सुरक्षा जांच के लिए सही SHA-256 चेकसम उपलब्ध नहीं है।"
            )
        }
        val installed = getInstalledAppInfo(context)
        if (manifest.versionCode <= installed.versionCode) {
            return@withContext ApkVerificationResult.Failed(
                messageEn = "Downloaded version must be newer than the installed version.",
                messageHi = "नया संस्करण वर्तमान इंस्टॉल किए गए संस्करण से बड़ा होना चाहिए।"
            )
        }
        downloadAndVerifyInternal(
            context = context,
            rawApkUrl = manifest.apkUrl,
            manifestUrl = manifestUrl,
            trustedHostsRaw = trustedHostsRaw,
            expectedSha256 = manifest.sha256,
            expectedManifestCertSha256 = manifest.signingCertSha256,
            expectedSizeBytes = manifest.sizeBytes,
            fallbackVersionName = manifest.versionName,
            requireStrictlyNewer = true,
            onProgress = onProgress,
            isCancelled = isCancelled
        )
    }

    private suspend fun downloadAndVerifyInternal(
        context: Context,
        rawApkUrl: String,
        manifestUrl: String,
        trustedHostsRaw: String,
        expectedSha256: String,
        expectedManifestCertSha256: String,
        expectedSizeBytes: Long,
        fallbackVersionName: String,
        requireStrictlyNewer: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit,
        isCancelled: () -> Boolean
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        val isDriveApk = GoogleDriveUrlHelper.isGoogleDriveUrl(rawApkUrl)
        val normalizedApkUrl = if (isDriveApk) {
            GoogleDriveUrlHelper.toDirectDownloadUrl(rawApkUrl)
        } else {
            rawApkUrl.trim()
        }
        val driveFileId = if (isDriveApk) GoogleDriveUrlHelper.extractFileId(rawApkUrl) else null
        val allowedHosts = UpdateUrlValidator.buildEffectiveTrustedHosts(
            manifestUrl.ifBlank { normalizedApkUrl },
            trustedHostsRaw
        ).let { base ->
            if (isDriveApk) base + GoogleDriveUrlHelper.DRIVE_TRUSTED_HOSTS else base
        }
        val apkUri = UpdateUrlValidator.validateHttpsUrl(normalizedApkUrl, allowedHosts)
            .getOrElse { err ->
                return@withContext ApkVerificationResult.Failed(
                    messageEn = err.message ?: "APK URL failed security validation.",
                    messageHi = "APK URL सुरक्षा जांच में विफल रहा।"
                )
            }

        val installed = getInstalledAppInfo(context)
        val partFile = resolveSafeUpdateFile(context, "update_download.apk.part")
        partFile.delete()

        try {
            val downloadResult = executeWithValidatedRedirects(
                initialUri = apkUri,
                allowedHosts = allowedHosts,
                allowDriveConfirm = isDriveApk,
                driveFileId = driveFileId
            ) { response ->
                if (!response.isSuccessful) {
                    return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                        messageEn = "Download failed (HTTP ${response.code}).",
                        messageHi = "डाउनलोड विफल (HTTP ${response.code})।"
                    )
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (isDriveApk && contentType.contains("text/html")) {
                    return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                        messageEn = "Google Drive blocked direct download (private file or quota limit). Ensure sharing is 'Anyone with the link' or tap Download Page.",
                        messageHi = "Google Drive से सीधा डाउनलोड नहीं हो सका। फ़ाइल शेयरिंग 'Anyone with the link' जांचें या 'डाउनलोड पेज खोलें' दबाएँ।"
                    )
                }
                val body = response.body ?: return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                    messageEn = "Empty APK response received.",
                    messageHi = "डाउनलोड की गई फ़ाइल खाली है।"
                )
                val headerLen = body.contentLength()
                val expectedTotal = when {
                    headerLen > 0L -> headerLen
                    expectedSizeBytes > 0L -> expectedSizeBytes
                    else -> -1L
                }
                if (headerLen > AppUpdateConstants.MAX_APK_BYTES) {
                    return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                        messageEn = "APK file exceeds maximum permitted size.",
                        messageHi = "APK फ़ाइल अनुमत सीमा से बड़ी है।"
                    )
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var totalRead = 0L
                var lastEmitTime = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            if (isCancelled()) {
                                partFile.delete()
                                return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                                    messageEn = "Download cancelled.",
                                    messageHi = "डाउनलोड रद्द किया गया।"
                                )
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            totalRead += read
                            if (totalRead > AppUpdateConstants.MAX_APK_BYTES) {
                                partFile.delete()
                                return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                                    messageEn = "APK download exceeded maximum safe size limit.",
                                    messageHi = "APK डाउनलोड अधिकतम सुरक्षा सीमा से अधिक हो गया।"
                                )
                            }
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 120L || (expectedTotal > 0L && totalRead >= expectedTotal)) {
                                lastEmitTime = now
                                val pct = if (expectedTotal > 0L) {
                                    ((totalRead * 100L) / expectedTotal).toInt().coerceIn(0, 100)
                                } else 0
                                onProgress(totalRead, expectedTotal.coerceAtLeast(0L), pct)
                            }
                        }
                        output.flush()
                    }
                }

                if (totalRead <= 0L) {
                    partFile.delete()
                    return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                        messageEn = "Downloaded APK file is empty.",
                        messageHi = "डाउनलोड की गई APK फ़ाइल खाली है।"
                    )
                }

                val computedSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                if (expectedSha256.isNotBlank() && !UpdateUrlValidator.constantTimeEqualsHex(computedSha256, expectedSha256)) {
                    partFile.delete()
                    return@executeWithValidatedRedirects ApkVerificationResult.Failed(
                        messageEn = "File integrity check failed (SHA-256 mismatch). File deleted for safety.",
                        messageHi = "फ़ाइल सुरक्षा जांच विफल (SHA-256 मेल नहीं खाया)। फ़ाइल हटा दी गई।"
                    )
                }

                // Atomically verify APK archive metadata & signing certificate before promoting
                val verifyResult = verifyApkArchiveAndSignature(
                    context = context,
                    apkFile = partFile,
                    installed = installed,
                    expectedManifestCertSha256 = expectedManifestCertSha256,
                    fallbackVersionName = fallbackVersionName,
                    requireStrictlyNewer = requireStrictlyNewer,
                    computedSha256 = computedSha256
                )
                if (verifyResult is ApkVerificationResult.Failed) {
                    partFile.delete()
                    return@executeWithValidatedRedirects verifyResult
                }

                val verified = verifyResult as ApkVerificationResult.Verified
                val finalFile = resolveSafeUpdateFile(context, "update_${verified.versionCode}.apk")
                // Clean up older downloaded APKs and promote verified file
                clearOtherApks(context, finalFile.name)
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                verified.copy(
                    absolutePath = finalFile.absolutePath,
                    fileName = finalFile.name,
                    sizeBytes = finalFile.length()
                )
            }
            downloadResult
        } catch (e: IOException) {
            partFile.delete()
            ApkVerificationResult.Failed(
                messageEn = "Network error during download: ${e.localizedMessage ?: "connection lost"}",
                messageHi = "डाउनलोड के दौरान नेटवर्क त्रुटि। पुनः प्रयास करें।"
            )
        } catch (e: SecurityException) {
            partFile.delete()
            ApkVerificationResult.Failed(
                messageEn = e.message ?: "Blocked by download security rules.",
                messageHi = "सुरक्षा नियमों ने इस डाउनलोड को रोक दिया।"
            )
        } catch (e: Exception) {
            partFile.delete()
            ApkVerificationResult.Failed(
                messageEn = e.localizedMessage ?: "Failed to download APK.",
                messageHi = "APK डाउनलोड विफल रहा।"
            )
        }
    }

    private fun verifyApkArchiveAndSignature(
        context: Context,
        apkFile: File,
        installed: InstalledAppInfo,
        expectedManifestCertSha256: String,
        fallbackVersionName: String,
        requireStrictlyNewer: Boolean,
        computedSha256: String
    ): ApkVerificationResult {
        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfoWithSignatures(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Failed(
                messageEn = "Downloaded file is not a valid Android APK package.",
                messageHi = "डाउनलोड की गई फ़ाइल एक मान्य Android APK नहीं है।"
            )

        if (archiveInfo.packageName != installed.packageName) {
            return ApkVerificationResult.Failed(
                messageEn = "APK package name (${archiveInfo.packageName}) does not match this app. Installation blocked.",
                messageHi = "APK पैकेज नाम मेल नहीं खाता। इंस्टॉलेशन रोक दिया गया।"
            )
        }

        val archiveVersionCode = extractVersionCode(archiveInfo)
        val versionInvalid = if (requireStrictlyNewer) {
            archiveVersionCode <= installed.versionCode
        } else {
            archiveVersionCode < installed.versionCode
        }
        if (versionInvalid) {
            return ApkVerificationResult.Failed(
                messageEn = "APK versionCode ($archiveVersionCode) is older than installed (${installed.versionCode}). Downgrade blocked to protect data.",
                messageHi = "डाउनलोड किया गया संस्करण वर्तमान संस्करण से पुराना है। डेटा सुरक्षित रखने के लिए इसे ब्लॉक किया गया।"
            )
        }

        val archiveCerts = extractSigningCertSha256Set(archiveInfo)
        if (archiveCerts.isEmpty()) {
            return ApkVerificationResult.Failed(
                messageEn = "APK is unsigned or its certificate could not be read. Installation blocked.",
                messageHi = "APK हस्ताक्षरित नहीं है या प्रमाणपत्र पढ़ा नहीं जा सका।"
            )
        }

        if (expectedManifestCertSha256.isNotBlank()) {
            val expectedManifestCert = UpdateUrlValidator.normalizeHex(expectedManifestCertSha256)
            if (archiveCerts.none { UpdateUrlValidator.constantTimeEqualsHex(it, expectedManifestCert) }) {
                return ApkVerificationResult.Failed(
                    messageEn = "APK signing certificate does not match the official manifest fingerprint. File deleted.",
                    messageHi = "APK हस्ताक्षर प्रमाणपत्र आधिकारिक फ़िंगरप्रिंट से मेल नहीं खाया।"
                )
            }
        }

        if (installed.signingCertSha256List.isNotEmpty()) {
            val matchesInstalledSigner = archiveCerts.any { archiveCert ->
                installed.signingCertSha256List.any { installedCert ->
                    UpdateUrlValidator.constantTimeEqualsHex(archiveCert, installedCert)
                }
            }
            if (!matchesInstalledSigner) {
                return ApkVerificationResult.Failed(
                    messageEn = "APK is signed with a different developer key than the installed app. Data-safe update requires matching signing key.",
                    messageHi = "APK की साइनिंग कुंजी इंस्टॉल ऐप से अलग है। डेटा सुरक्षित रखने के लिए इसे ब्लॉक किया गया।"
                )
            }
        }

        return ApkVerificationResult.Verified(
            absolutePath = apkFile.absolutePath,
            fileName = apkFile.name,
            sizeBytes = apkFile.length(),
            sha256Hex = computedSha256,
            signingCertSha256Hex = archiveCerts.first(),
            versionName = archiveInfo.versionName.orEmpty().ifBlank { fallbackVersionName.ifBlank { "latest" } },
            versionCode = archiveVersionCode
        )
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun launchUnknownAppSourcesSettings(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    fun launchOfficialPackageInstaller(context: Context, verified: ApkVerificationResult.Verified): Result<Unit> {
        return try {
            val file = resolveSafeUpdateFile(context, verified.fileName)
            if (!file.exists()) {
                return Result.failure(IllegalStateException("Verified APK file is no longer available. Please download again."))
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openOfficialDownloadPage(context: Context, url: String, manifestUrl: String, trustedHostsRaw: String): Result<Unit> {
        val allowedHosts = UpdateUrlValidator.buildEffectiveTrustedHosts(
            manifestUrl.ifBlank { url },
            trustedHostsRaw
        )
        val uri = UpdateUrlValidator.validateHttpsUrl(url, allowedHosts)
            .getOrElse { return Result.failure(it) }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri.toString())).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun clearOtherApks(context: Context, keepFileName: String) {
        getUpdatesDir(context).listFiles()?.forEach { file ->
            if (file.isFile && file.name != keepFileName && file.name.endsWith(".apk")) {
                file.delete()
            }
        }
    }

    private inline fun <T> executeWithValidatedRedirects(
        initialUri: URI,
        allowedHosts: Set<String>,
        allowDriveConfirm: Boolean = false,
        driveFileId: String? = null,
        handler: (Response) -> T
    ): T {
        var currentUri = initialUri
        var usedDriveConfirm = false
        for (hop in 0..AppUpdateConstants.MAX_REDIRECTS) {
            val request = Request.Builder()
                .url(currentUri.toString())
                .header("Accept", "application/json, application/vnd.android.package-archive, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val isRedirect = response.code in listOf(301, 302, 303, 307, 308)
                if (isRedirect) {
                    val location = response.header("Location")
                        ?: throw SecurityException("Redirect missing Location header.")
                    val resolved = currentUri.resolve(location)
                    val validated = UpdateUrlValidator.validateHttpsUrl(resolved.toString(), allowedHosts)
                        .getOrElse { err ->
                            throw SecurityException("Blocked redirect: ${err.message}")
                        }
                    currentUri = validated
                } else {
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (allowDriveConfirm && !usedDriveConfirm && response.isSuccessful && contentType.contains("text/html")) {
                        val body = response.body
                        val len = body?.contentLength() ?: -1L
                        if (body != null && len <= AppUpdateConstants.MAX_MANIFEST_BYTES) {
                            val html = readBoundedBytes(body.byteStream(), AppUpdateConstants.MAX_MANIFEST_BYTES).toString(Charsets.UTF_8)
                            val confirmUrl = GoogleDriveUrlHelper.extractConfirmDownloadUrlFromHtml(html, driveFileId)
                            if (confirmUrl != null) {
                                val validated = UpdateUrlValidator.validateHttpsUrl(confirmUrl, allowedHosts)
                                    .getOrElse { err -> throw SecurityException("Blocked Drive confirm redirect: ${err.message}") }
                                usedDriveConfirm = true
                                currentUri = validated
                                return@use
                            }
                            // No confirmation form found (e.g., private file or login page); return clear error via handler
                            throw IOException("Google Drive returned a login/permission page. Set file sharing to 'Anyone with the link (Viewer)'.")
                        }
                    }
                    return handler(response)
                }
            }
        }
        throw IOException("Too many redirects from update server.")
    }

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                total += n
                if (total > maxBytes) throw IOException("Response exceeds maximum allowed size.")
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfoWithSignatures(pm: PackageManager, packageName: String): PackageInfo? {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(packageName, flags)
            }
        } catch (e: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfoWithSignatures(pm: PackageManager, apkPath: String): PackageInfo? {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, flags)
            }
        } catch (e: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractVersionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSigningCertSha256Set(info: PackageInfo): Set<String> {
        val rawCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return rawCerts.mapNotNull { sig ->
            val bytes = sig?.toByteArray() ?: return@mapNotNull null
            md.reset()
            md.digest(bytes).joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
