package com.example.update

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

@JsonClass(generateAdapter = true)
data class AppUpdateManifest(
    val packageName: String = "",
    val versionCode: Long = 0L,
    val versionName: String = "",
    val apkUrl: String = "",
    val downloadPageUrl: String = "",
    val sha256: String = "",
    val signingCertSha256: String = "",
    val sizeBytes: Long = 0L,
    val releaseDate: String = "",
    val changelog: String = "",
    val changelogHi: String = "",
    val minSupportedVersionCode: Long = 0L
)

data class InstalledAppInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signingCertSha256List: Set<String>
) {
    val primaryCertFingerprint: String
        get() = signingCertSha256List.firstOrNull().orEmpty()
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val manifest: AppUpdateManifest) : UpdateCheckResult()
    data class UpToDate(val latestVersionName: String, val latestVersionCode: Long) : UpdateCheckResult()
    data object NotConfigured : UpdateCheckResult()
    data class Error(val messageEn: String, val messageHi: String) : UpdateCheckResult()
}

sealed class ApkVerificationResult {
    data class Verified(
        val absolutePath: String,
        val fileName: String,
        val sizeBytes: Long,
        val sha256Hex: String,
        val signingCertSha256Hex: String,
        val versionName: String,
        val versionCode: Long
    ) : ApkVerificationResult()

    data class Failed(val messageEn: String, val messageHi: String) : ApkVerificationResult()
}

data class AppUpdateUiState(
    val installedVersionName: String = "",
    val installedVersionCode: Long = 1L,
    val installedPackageName: String = "",
    val installedCertSha256: String = "",
    val configuredDirectApkUrl: String = "",
    val configuredManifestUrl: String = "",
    val configuredDownloadPageUrl: String = "",
    val configuredTrustedHostsRaw: String = "",
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusMessage: String = "",
    val isError: Boolean = false,
    val isUpToDate: Boolean = false,
    val availableManifest: AppUpdateManifest? = null,
    val verifiedApk: ApkVerificationResult.Verified? = null,
    val driveFallbackBrowserUrl: String = "",
    val lastCheckedMillis: Long = 0L,
    val needsUnknownSourcePermission: Boolean = false,
    val showInstallConfirmDialog: Boolean = false
)

object UpdateUrlValidator {

    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun normalizeHex(raw: String): String {
        return raw.trim()
            .replace(":", "")
            .replace(" ", "")
            .replace("-", "")
            .lowercase(Locale.ROOT)
    }

    fun isValidSha256Hex(raw: String): Boolean {
        return SHA256_REGEX.matches(normalizeHex(raw))
    }

    fun parseTrustedHosts(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split(',', ';', '\n', ' ')
            .map { it.trim().lowercase(Locale.ROOT).trimStart('.').substringBefore('/') }
            .filter { it.isNotBlank() && isSafeHostLiteral(it) }
            .toSet()
    }

    fun buildEffectiveTrustedHosts(manifestUrl: String, configuredHostsRaw: String): Set<String> {
        val explicit = parseTrustedHosts(configuredHostsRaw)
        val manifestHost = runCatching { URI(manifestUrl.trim()).host?.lowercase(Locale.ROOT) }.getOrNull()
        val combined = mutableSetOf<String>()
        combined.addAll(explicit)
        if (!manifestHost.isNullOrBlank() && isSafeHostLiteral(manifestHost)) {
            combined.add(manifestHost)
        }
        if (GoogleDriveUrlHelper.isGoogleDriveUrl(manifestUrl) ||
            explicit.any { GoogleDriveUrlHelper.DRIVE_TRUSTED_HOSTS.contains(it) }
        ) {
            combined.addAll(GoogleDriveUrlHelper.DRIVE_TRUSTED_HOSTS)
        }
        return combined
    }

    fun validateHttpsUrl(urlRaw: String, allowedHosts: Set<String> = emptySet()): Result<URI> {
        val trimmed = urlRaw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Update URL is empty."))
        }
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL syntax."))
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            return Result.failure(IllegalArgumentException("Only secure HTTPS URLs are allowed."))
        }
        if (!uri.userInfo.isNullOrEmpty()) {
            return Result.failure(IllegalArgumentException("URLs containing credentials are not allowed."))
        }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: return Result.failure(IllegalArgumentException("URL is missing a valid hostname."))

        if (!isSafeHostLiteral(host)) {
            return Result.failure(IllegalArgumentException("Local, private, or unsafe host addresses are blocked."))
        }

        if (allowedHosts.isNotEmpty() && !isHostAllowed(host, allowedHosts)) {
            return Result.failure(IllegalArgumentException("Untrusted server host: $host"))
        }

        return Result.success(uri)
    }

    fun isHostAllowed(host: String, allowedHosts: Set<String>): Boolean {
        val normalized = host.lowercase(Locale.ROOT)
        return allowedHosts.any { allowed ->
            val clean = allowed.lowercase(Locale.ROOT)
            normalized == clean || normalized.endsWith(".$clean")
        }
    }

    fun isSafeHostLiteral(host: String): Boolean {
        val lower = host.trim().lowercase(Locale.ROOT).trim('[', ']').trimEnd('.')
        if (lower.isEmpty()) return false
        if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local")) {
            return false
        }
        if (lower == "metadata.google.internal") return false

        // Reject IPv4 literals in loopback, unspecified, private, link-local, or CGNAT ranges
        val ipv4Parts = lower.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            val isPrivateOrLoopback = when {
                a == 0 -> true
                a == 10 -> true
                a == 127 -> true
                a == 169 && b == 254 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && b == 168 -> true
                a == 100 && b in 64..127 -> true
                else -> false
            }
            if (isPrivateOrLoopback) return false
        }

        // Reject IPv6 loopback, link-local, or unique-local addresses
        if (lower.contains(':')) {
            val addr = runCatching { InetAddress.getByName(lower) }.getOrNull()
            if (addr is Inet6Address) {
                if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
                    return false
                }
                val firstByte = addr.address.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                if ((firstByte and 0xFE) == 0xFC) return false // fc00::/7 unique local
            }
            if (lower == "::1" || lower == "::") return false
        }

        return true
    }

    fun constantTimeEqualsHex(a: String, b: String): Boolean {
        val na = normalizeHex(a)
        val nb = normalizeHex(b)
        if (na.isEmpty() || na.length != nb.length) return false
        var diff = 0
        for (i in na.indices) {
            diff = diff or (na[i].code xor nb[i].code)
        }
        return diff == 0
    }

    fun formatCertFingerprint(hex: String): String {
        val clean = normalizeHex(hex).uppercase(Locale.ROOT)
        if (clean.length < 16) return clean
        return clean.chunked(2).joinToString(":")
    }

    fun shortFingerprint(hex: String): String {
        val clean = normalizeHex(hex).uppercase(Locale.ROOT)
        return if (clean.length >= 16) {
            "${clean.take(8)}…${clean.takeLast(8)}"
        } else clean
    }
}

object UpdateManifestParser {

    private val moshi: Moshi = Moshi.Builder().build()
    private val adapter = moshi.adapter(AppUpdateManifest::class.java)

    fun parseAndValidate(
        jsonBody: String,
        expectedPackageName: String,
        trustedHosts: Set<String>
    ): Result<AppUpdateManifest> {
        if (jsonBody.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty update manifest received."))
        }
        val parsed = try {
            adapter.fromJson(jsonBody)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid update manifest JSON format."))
        } ?: return Result.failure(IllegalArgumentException("Could not parse update manifest."))

        if (parsed.versionCode <= 0L) {
            return Result.failure(IllegalArgumentException("Manifest versionCode must be greater than 0."))
        }
        if (parsed.versionName.isBlank()) {
            return Result.failure(IllegalArgumentException("Manifest versionName is required."))
        }
        if (parsed.packageName.isNotBlank() && parsed.packageName.trim() != expectedPackageName) {
            return Result.failure(
                IllegalArgumentException("Manifest packageName (${parsed.packageName}) does not match installed app ($expectedPackageName).")
            )
        }
        if (parsed.sizeBytes < 0L || parsed.sizeBytes > AppUpdateConstants.MAX_APK_BYTES) {
            return Result.failure(IllegalArgumentException("Manifest APK size is outside allowed bounds."))
        }

        val hasApkUrl = parsed.apkUrl.isNotBlank()
        val hasPageUrl = parsed.downloadPageUrl.isNotBlank()
        if (!hasApkUrl && !hasPageUrl) {
            return Result.failure(IllegalArgumentException("Manifest must provide apkUrl or downloadPageUrl."))
        }
        var normalizedApkUrl = parsed.apkUrl.trim()
        var normalizedPageUrl = parsed.downloadPageUrl.trim()
        if (hasApkUrl) {
            if (GoogleDriveUrlHelper.isGoogleDriveUrl(normalizedApkUrl) && !GoogleDriveUrlHelper.isDriveFolderUrl(normalizedApkUrl)) {
                normalizedApkUrl = GoogleDriveUrlHelper.toDirectDownloadUrl(normalizedApkUrl)
                if (normalizedPageUrl.isBlank()) {
                    normalizedPageUrl = GoogleDriveUrlHelper.toBrowserViewUrl(parsed.apkUrl)
                }
            }
            UpdateUrlValidator.validateHttpsUrl(normalizedApkUrl, trustedHosts)
                .onFailure { return Result.failure(it) }
            if (!UpdateUrlValidator.isValidSha256Hex(parsed.sha256)) {
                return Result.failure(
                    IllegalArgumentException("Direct APK download requires a valid 64-character SHA-256 checksum.")
                )
            }
        }
        if (normalizedPageUrl.isNotBlank()) {
            UpdateUrlValidator.validateHttpsUrl(normalizedPageUrl, trustedHosts)
                .onFailure { return Result.failure(it) }
        }
        if (parsed.signingCertSha256.isNotBlank() && !UpdateUrlValidator.isValidSha256Hex(parsed.signingCertSha256)) {
            return Result.failure(IllegalArgumentException("Invalid signingCertSha256 format in manifest."))
        }

        return Result.success(
            parsed.copy(
                packageName = parsed.packageName.trim().ifBlank { expectedPackageName },
                versionName = parsed.versionName.trim(),
                apkUrl = normalizedApkUrl,
                downloadPageUrl = normalizedPageUrl,
                sha256 = UpdateUrlValidator.normalizeHex(parsed.sha256),
                signingCertSha256 = UpdateUrlValidator.normalizeHex(parsed.signingCertSha256),
                releaseDate = parsed.releaseDate.trim(),
                changelog = parsed.changelog.trim(),
                changelogHi = parsed.changelogHi.trim()
            )
        )
    }

    fun evaluateUpdate(
        manifest: AppUpdateManifest,
        installedVersionCode: Long
    ): UpdateCheckResult {
        return if (manifest.versionCode > installedVersionCode) {
            UpdateCheckResult.UpdateAvailable(manifest)
        } else {
            UpdateCheckResult.UpToDate(
                latestVersionName = manifest.versionName,
                latestVersionCode = manifest.versionCode
            )
        }
    }
}

object GoogleDriveUrlHelper {
    val DRIVE_TRUSTED_HOSTS: Set<String> = setOf(
        "drive.google.com",
        "drive.usercontent.google.com",
        "docs.google.com"
    )

    private val FILE_ID_PATTERN = Regex("^[A-Za-z0-9_-]{10,120}$")
    private val PATH_FILE_ID_REGEX = Regex("/file/d/([A-Za-z0-9_-]{10,120})")
    private val FOLDER_ID_REGEX = Regex("/drive(?:/u/\\d+)?/folders/([A-Za-z0-9_-]{10,120})")
    private val FORM_ACTION_REGEX = Regex("""action=["'](https://(?:drive\.usercontent\.google\.com|drive\.google\.com)/[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val INPUT_NAME_VALUE_REGEX = Regex("""<input[^>]*name=["']([^"']+)["'][^>]*value=["']([^"']*)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val INPUT_VALUE_NAME_REGEX = Regex("""<input[^>]*value=["']([^"']*)["'][^>]*name=["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val ALLOWED_FORM_PARAMS = setOf("id", "export", "confirm", "uuid", "at")

    fun isGoogleDriveUrl(urlRaw: String): Boolean {
        val trimmed = urlRaw.trim()
        if (trimmed.isEmpty()) return false
        val host = runCatching { URI(trimmed).host?.lowercase(Locale.ROOT)?.trimEnd('.') }.getOrNull()
            ?: return false
        return DRIVE_TRUSTED_HOSTS.contains(host)
    }

    fun isDriveFolderUrl(urlRaw: String): Boolean {
        if (!isGoogleDriveUrl(urlRaw)) return false
        val path = runCatching { URI(urlRaw.trim()).path.orEmpty() }.getOrNull().orEmpty()
        return FOLDER_ID_REGEX.containsMatchIn(path)
    }

    fun extractFileId(urlRaw: String): String? {
        val uri = UpdateUrlValidator.validateHttpsUrl(urlRaw, DRIVE_TRUSTED_HOSTS).getOrNull()
            ?: return null
        val path = uri.path.orEmpty()
        if (FOLDER_ID_REGEX.containsMatchIn(path)) return null

        PATH_FILE_ID_REGEX.find(path)?.groupValues?.getOrNull(1)?.let { id ->
            if (FILE_ID_PATTERN.matches(id)) return id
        }

        val query = uri.rawQuery.orEmpty()
        if (query.isNotBlank()) {
            query.split('&').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val key = pair.substring(0, idx)
                    val value = runCatching {
                        java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    }.getOrDefault("")
                    if (key == "id" && FILE_ID_PATTERN.matches(value)) {
                        return value
                    }
                }
            }
        }
        return null
    }

    fun toUcDownloadUrl(urlRaw: String): String {
        val trimmed = urlRaw.trim()
        if (!isGoogleDriveUrl(trimmed) || isDriveFolderUrl(trimmed)) return trimmed
        val fileId = extractFileId(trimmed) ?: return trimmed
        return "https://drive.google.com/uc?export=download&id=$fileId"
    }

    fun toDirectDownloadUrl(urlRaw: String): String {
        val trimmed = urlRaw.trim()
        if (!isGoogleDriveUrl(trimmed) || isDriveFolderUrl(trimmed)) return trimmed
        val fileId = extractFileId(trimmed) ?: return trimmed
        return "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
    }

    fun isValidDirectApkDownloadUrl(urlRaw: String): Boolean {
        val trimmed = urlRaw.trim()
        if (trimmed.isEmpty()) return false
        if (!isGoogleDriveUrl(trimmed)) {
            return UpdateUrlValidator.validateHttpsUrl(trimmed).isSuccess
        }
        if (isDriveFolderUrl(trimmed)) return false
        return extractFileId(trimmed) != null
    }

    fun toBrowserViewUrl(urlRaw: String): String {
        val trimmed = urlRaw.trim()
        if (!isGoogleDriveUrl(trimmed)) return trimmed
        if (isDriveFolderUrl(trimmed)) return trimmed
        val fileId = extractFileId(trimmed) ?: return trimmed
        return "https://drive.google.com/file/d/$fileId/view"
    }

    /**
     * Parses Google Drive's large-file virus-scan HTML confirmation page and returns
     * a validated HTTPS download URL pointing strictly to official Drive hosts.
     */
    fun extractConfirmDownloadUrlFromHtml(html: String, fallbackFileId: String? = null): String? {
        if (html.isBlank()) return null
        val actionRaw = FORM_ACTION_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.replace("&amp;", "&")
        if (actionRaw == null) {
            // Fallback: older Google Drive virus-scan confirmation page uses <a href="...confirm=...">
            val hrefConfirm = Regex(
                """href=["'](https://(?:drive\.google\.com|drive\.usercontent\.google\.com)/[^"']*confirm=[^"']+)["']""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)?.replace("&amp;", "&")
            if (!hrefConfirm.isNullOrBlank() && UpdateUrlValidator.validateHttpsUrl(hrefConfirm, DRIVE_TRUSTED_HOSTS).isSuccess) {
                return hrefConfirm
            }
            return null
        }
        val baseAction = actionRaw.substringBefore('?')
        if (UpdateUrlValidator.validateHttpsUrl(baseAction, DRIVE_TRUSTED_HOSTS).isFailure) {
            return null
        }

        val params = linkedMapOf<String, String>()
        INPUT_NAME_VALUE_REGEX.findAll(html).forEach { m ->
            val key = m.groupValues[1].lowercase(Locale.ROOT)
            val value = m.groupValues[2].replace("&amp;", "&")
            if (key in ALLOWED_FORM_PARAMS && value.isNotBlank()) {
                params[key] = value
            }
        }
        INPUT_VALUE_NAME_REGEX.findAll(html).forEach { m ->
            val value = m.groupValues[1].replace("&amp;", "&")
            val key = m.groupValues[2].lowercase(Locale.ROOT)
            if (key in ALLOWED_FORM_PARAMS && value.isNotBlank() && !params.containsKey(key)) {
                params[key] = value
            }
        }
        if (!params.containsKey("id") && !fallbackFileId.isNullOrBlank() && FILE_ID_PATTERN.matches(fallbackFileId)) {
            params["id"] = fallbackFileId
        }
        if (!params.containsKey("id")) return null
        if (!params.containsKey("export")) params["export"] = "download"
        if (!params.containsKey("confirm")) params["confirm"] = "t"

        val encodedQuery = params.entries.joinToString("&") { (k, v) ->
            "$k=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }
        val finalUrl = "$baseAction?$encodedQuery"
        return if (UpdateUrlValidator.validateHttpsUrl(finalUrl, DRIVE_TRUSTED_HOSTS).isSuccess) {
            finalUrl
        } else {
            null
        }
    }
}

object AppUpdateConstants {
    const val MAX_MANIFEST_BYTES = 256 * 1024L // 256 KB
    const val MAX_APK_BYTES = 250L * 1024L * 1024L // 250 MB
    const val MAX_REDIRECTS = 5
    const val UPDATES_SUBDIR = "updates"

    fun sampleManifestJson(packageName: String, signingCertSha256: String): String = """
        {
          "packageName": "$packageName",
          "versionCode": 2,
          "versionName": "1.1",
          "apkUrl": "https://drive.google.com/file/d/YOUR_APK_FILE_ID/view?usp=sharing",
          "downloadPageUrl": "https://drive.google.com/drive/folders/YOUR_FOLDER_ID",
          "sha256": "<64-char-apk-sha256-hex>",
          "signingCertSha256": "$signingCertSha256",
          "sizeBytes": 66000000,
          "releaseDate": "2026-12-30",
          "changelog": "Bug fixes and performance improvements",
          "changelogHi": "बग सुधार और बेहतर प्रदर्शन"
        }
    """.trimIndent()
}
