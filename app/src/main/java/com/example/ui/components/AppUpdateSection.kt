package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.LocalFinanceColors
import com.example.update.AppUpdateConstants
import com.example.update.AppUpdateUiState
import com.example.update.GoogleDriveUrlHelper
import com.example.update.UpdateUrlValidator
import com.example.util.Formatters

@Composable
fun AppUpdateSectionCard(
    updateState: AppUpdateUiState,
    onCheckForUpdates: () -> Unit,
    onDownloadLatestApk: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenDownloadPage: () -> Unit,
    onRequestInstallApk: () -> Unit,
    onConfirmInstallApk: () -> Unit,
    onOpenUnknownSourceSettings: () -> Unit,
    onDismissInstallDialogs: () -> Unit,
    onSaveServerConfig: (directApkUrl: String, manifestUrl: String, downloadPageUrl: String, trustedHosts: String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val clipboard = LocalClipboardManager.current
    val isHi = s.isHindi

    var showServerConfigDialog by remember { mutableStateOf(false) }
    var showManifestGuideDialog by remember { mutableStateOf(false) }

    val manifest = updateState.availableManifest
    val verifiedApk = updateState.verifiedApk
    val hasDirectApkUrl = updateState.configuredDirectApkUrl.isNotBlank()
    val hasAnyUpdateLink = hasDirectApkUrl ||
        updateState.configuredManifestUrl.isNotBlank() ||
        updateState.configuredDownloadPageUrl.isNotBlank()
    val usingGoogleDrive = GoogleDriveUrlHelper.isGoogleDriveUrl(updateState.configuredDirectApkUrl) ||
        GoogleDriveUrlHelper.isGoogleDriveUrl(updateState.configuredManifestUrl) ||
        GoogleDriveUrlHelper.isGoogleDriveUrl(updateState.configuredDownloadPageUrl)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, finance.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Section header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = if (isHi) "ऐप अपडेट और APK डाउनलोड" else "App Update & APK Download",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (isHi) "ऐप अपडेट और APK डाउनलोड" else "App Update & APK Download",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { showServerConfigDialog = true },
                    modifier = Modifier.testTag("configure_update_server_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SettingsEthernet,
                        contentDescription = if (isHi) "अपडेट सर्वर सेट करें" else "Configure official update server",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Installed vs Latest Version Row
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isHi) "वर्तमान संस्करण" else "Current Version",
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.mutedText
                            )
                            Text(
                                text = "v${updateState.installedVersionName.ifBlank { "1.0" }} (${updateState.installedVersionCode})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = if (isHi) "नवीनतम उपलब्ध" else "Latest Available",
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.mutedText
                            )
                            Text(
                                text = when {
                                    manifest != null -> "v${manifest.versionName} (${manifest.versionCode})"
                                    updateState.isUpToDate -> "v${updateState.installedVersionName} (${if (isHi) "नवीनतम" else "Latest"})"
                                    else -> if (isHi) "जांच बाकी" else "Not checked"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (manifest != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (updateState.lastCheckedMillis > 0L) {
                        Text(
                            text = (if (isHi) "अंतिम जांच: " else "Last checked: ") +
                                Formatters.formatDateTime(updateState.lastCheckedMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = finance.mutedText
                        )
                    }
                }
            }

            // Update Available Details Card
            if (manifest != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isHi) {
                                    "नया अपडेट उपलब्ध: v${manifest.versionName}"
                                } else {
                                    "Update Available: v${manifest.versionName}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (manifest.sizeBytes > 0L) {
                                Text(
                                    text = "${if (isHi) "आकार" else "Size"}: ${Formatters.formatFileSize(manifest.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (manifest.releaseDate.isNotBlank()) {
                                Text(
                                    text = "${if (isHi) "रिलीज़" else "Released"}: ${manifest.releaseDate}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        val notes = if (isHi && manifest.changelogHi.isNotBlank()) {
                            manifest.changelogHi
                        } else {
                            manifest.changelog
                        }
                        if (notes.isNotBlank()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            Text(
                                text = if (isHi) "नया क्या है (What's New):" else "What's New:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = notes,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // Status / Feedback Banner
            if (updateState.statusMessage.isNotBlank()) {
                val bg = when {
                    updateState.isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    updateState.isUpToDate || verifiedApk != null -> finance.income.copy(alpha = 0.12f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                }
                val fg = when {
                    updateState.isError -> MaterialTheme.colorScheme.error
                    updateState.isUpToDate || verifiedApk != null -> finance.income
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = bg
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                updateState.isError -> Icons.Rounded.ErrorOutline
                                updateState.isUpToDate || verifiedApk != null -> Icons.Rounded.CheckCircle
                                else -> Icons.Rounded.SystemUpdate
                            },
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = updateState.statusMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = fg
                        )
                    }
                }
            }

            // Live Download Progress
            if (updateState.isDownloading) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (updateState.totalBytes > 0L) {
                                "${updateState.downloadProgressPercent}% • ${Formatters.formatFileSize(updateState.downloadedBytes)} / ${Formatters.formatFileSize(updateState.totalBytes)}"
                            } else {
                                Formatters.formatFileSize(updateState.downloadedBytes)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(
                            onClick = onCancelDownload,
                            modifier = Modifier.testTag("cancel_apk_download_btn")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isHi) "रद्द करें" else "Cancel", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (updateState.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { (updateState.downloadProgressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }

            // Primary Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (updateState.configuredManifestUrl.isBlank()) {
                            showServerConfigDialog = true
                        } else {
                            onCheckForUpdates()
                        }
                    },
                    enabled = !updateState.isChecking && !updateState.isDownloading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("check_updates_btn")
                ) {
                    if (updateState.isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isHi) "अपडेट जांचें" else "Check for Updates",
                        maxLines = 1,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = {
                        if (!hasAnyUpdateLink) {
                            showServerConfigDialog = true
                        } else {
                            onDownloadLatestApk()
                        }
                    },
                    enabled = !updateState.isDownloading && !updateState.isChecking,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("download_latest_apk_btn")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (manifest != null) {
                            if (isHi) "अपडेट डाउनलोड" else "Download Update"
                        } else if (!hasAnyUpdateLink) {
                            if (isHi) "APK लिंक सेट करें" else "Set APK Link"
                        } else {
                            if (isHi) "APK डाउनलोड" else "Download Latest APK"
                        },
                        maxLines = 1,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Install Verified APK Button
            if (verifiedApk != null) {
                Button(
                    onClick = onRequestInstallApk,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("install_apk_btn")
                ) {
                    Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isHi) {
                            "APK इंस्टॉल करें (v${verifiedApk.versionName} • सत्यापित)"
                        } else {
                            "Install APK (v${verifiedApk.versionName} • Verified)"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Secondary row: Open in Browser fallback & Setup Guide
            val hasBrowserLink = updateState.driveFallbackBrowserUrl.isNotBlank() ||
                manifest?.downloadPageUrl?.isNotBlank() == true ||
                hasDirectApkUrl ||
                updateState.configuredDownloadPageUrl.isNotBlank()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasBrowserLink) {
                    TextButton(
                        onClick = onOpenDownloadPage,
                        modifier = Modifier.testTag("open_official_download_page_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (updateState.driveFallbackBrowserUrl.isNotBlank()) {
                                if (isHi) "ब्राउज़र में खोलें" else "Open in Browser"
                            } else {
                                if (isHi) "Drive लिंक खोलें" else "Open Drive Link"
                            }
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { showManifestGuideDialog = true },
                    modifier = Modifier.testTag("manifest_guide_btn")
                ) {
                    Text(if (isHi) "सेटअप गाइड" else "Setup Guide")
                }
            }

            // Security Verification Note
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                hasDirectApkUrl && isHi -> "बिना Google लॉगिन सीधा डाउनलोड सक्रिय • पैकेज व साइनिंग कुंजी सत्यापित"
                                hasDirectApkUrl -> "Direct No-Login Download Active • Package & signing key verified"
                                usingGoogleDrive && isHi -> "Google Drive अपडेट सक्रिय • HTTPS और साइनिंग कुंजी सत्यापित"
                                usingGoogleDrive -> "Google Drive Updates Active • HTTPS & signing key verified"
                                isHi -> "सुरक्षा: बिना लॉगिन HTTPS • पैकेज नाम व साइनिंग कुंजी सत्यापित"
                                else -> "Security: No-login HTTPS • Package name & signing key verified"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (updateState.installedCertSha256.isNotBlank()) {
                            Text(
                                text = "Key SHA-256: ${UpdateUrlValidator.shortFingerprint(updateState.installedCertSha256)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = finance.mutedText
                            )
                        }
                        if (!hasAnyUpdateLink) {
                            Text(
                                text = if (isHi) {
                                    "अभी कोई पब्लिक Google Drive APK लिंक सेट नहीं है। 'APK लिंक सेट करें' दबाएँ और Anyone with the link वाला APK लिंक पेस्ट करें (लॉगिन जरूरी नहीं)।"
                                } else {
                                    "No public Google Drive APK link is configured yet. Tap Set APK Link to paste your 'Anyone with the link – Viewer' APK URL (no Google login required)."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.mutedText
                            )
                        }
                    }
                }
            }
        }
    }

    // Install Confirmation Dialog (Never silently installs)
    if (updateState.showInstallConfirmDialog && verifiedApk != null) {
        AlertDialog(
            onDismissRequest = onDismissInstallDialogs,
            title = {
                Text(
                    if (isHi) "ऐप अपडेट इंस्टॉल करें?" else "Confirm APK Update",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (isHi) {
                            "आधिकारिक Android पैकेज इंस्टॉलर खोला जाएगा। आपका सभी व्यक्तिगत खर्च, आय और उधार डेटा सुरक्षित रहेगा।"
                        } else {
                            "The official Android package installer will open. Your previous app will not be uninstalled, and all personal and Udhaar data will be preserved."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider()
                    Text(
                        "v${updateState.installedVersionName} (${updateState.installedVersionCode}) → v${verifiedApk.versionName} (${verifiedApk.versionCode})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "${if (isHi) "आकार" else "Size"}: ${Formatters.formatFileSize(verifiedApk.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        "SHA-256: ${UpdateUrlValidator.shortFingerprint(verifiedApk.sha256Hex)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        if (isHi) "साइनिंग प्रमाणपत्र मिलान: सत्यापित ✓" else "Signing certificate match: Verified ✓",
                        style = MaterialTheme.typography.labelSmall,
                        color = finance.income,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmInstallApk,
                    modifier = Modifier.testTag("confirm_launch_installer_btn")
                ) {
                    Text(if (isHi) "इंस्टॉलर खोलें" else "Open Installer")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissInstallDialogs) {
                    Text(s.cancel)
                }
            }
        )
    }

    // Unknown App Sources Permission Dialog
    if (updateState.needsUnknownSourcePermission) {
        AlertDialog(
            onDismissRequest = onDismissInstallDialogs,
            title = {
                Text(
                    if (isHi) "इंस्टॉलेशन अनुमति आवश्यक है" else "Install Unknown Apps Permission",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (isHi) {
                        "सत्यापित अपडेट APK को Android पैकेज इंस्टॉलर से इंस्टॉल करने के लिए कृपया Settings में Expense Manager के लिए 'Allow from this source' चालू करें।"
                    } else {
                        "Android requires your permission to launch the package installer from Expense Manager. Tap Open Settings and enable 'Allow from this source', then return to install the verified update."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = onOpenUnknownSourceSettings) {
                    Text(if (isHi) "सेटिंग्स खोलें" else "Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissInstallDialogs) {
                    Text(s.cancel)
                }
            }
        )
    }

    // Configure Public Google Drive APK Link (No Login Required)
    if (showServerConfigDialog) {
        var directApkInput by remember(updateState.configuredDirectApkUrl) {
            mutableStateOf(updateState.configuredDirectApkUrl)
        }
        var manifestInput by remember(updateState.configuredManifestUrl) {
            mutableStateOf(updateState.configuredManifestUrl)
        }
        var pageInput by remember(updateState.configuredDownloadPageUrl) {
            mutableStateOf(updateState.configuredDownloadPageUrl)
        }
        var hostsInput by remember(updateState.configuredTrustedHostsRaw) {
            mutableStateOf(updateState.configuredTrustedHostsRaw)
        }

        AlertDialog(
            onDismissRequest = { showServerConfigDialog = false },
            title = {
                Text(
                    if (isHi) "पब्लिक Google Drive APK लिंक" else "Public Google Drive APK Link",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        if (isHi) {
                            "APK फ़ाइल को Google Drive पर 'Anyone with the link – Viewer' रखें और लिंक यहाँ पेस्ट करें। डाउनलोड के लिए Google लॉगिन की कोई ज़रूरत नहीं है।"
                        } else {
                            "Set your APK file on Google Drive to 'Anyone with the link – Viewer' and paste its link below. No Google Sign-In or OAuth is required to download."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = finance.mutedText
                    )
                    OutlinedTextField(
                        value = directApkInput,
                        onValueChange = { directApkInput = it },
                        label = { Text(if (isHi) "डायरेक्ट APK लिंक (बिना लॉगिन)" else "Direct Google Drive APK Link (No Login)") },
                        placeholder = { Text("https://drive.google.com/uc?export=download&id=FILE_ID") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("direct_apk_url_input")
                    )
                    HorizontalDivider(color = finance.cardBorder)
                    Text(
                        if (isHi) "वैकल्पिक (ऑटो वर्ज़न चेक के लिए):" else "Optional (for automatic version check):",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = finance.mutedText
                    )
                    OutlinedTextField(
                        value = manifestInput,
                        onValueChange = { manifestInput = it },
                        label = { Text(if (isHi) "version.json लिंक (वैकल्पिक)" else "version.json Drive Link (Optional)") },
                        placeholder = { Text("https://drive.google.com/file/d/.../view?usp=sharing") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_manifest_url_input")
                    )
                    OutlinedTextField(
                        value = pageInput,
                        onValueChange = { pageInput = it },
                        label = { Text(if (isHi) "Google Drive फ़ोल्डर लिंक (वैकल्पिक)" else "Google Drive Folder Link (Optional)") },
                        placeholder = { Text("https://drive.google.com/drive/folders/...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hostsInput,
                        onValueChange = { hostsInput = it },
                        label = { Text(if (isHi) "अतिरिक्त विश्वसनीय होस्ट (वैकल्पिक)" else "Extra Trusted Hosts (Optional)") },
                        placeholder = { Text("drive.google.com (auto-trusted)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveServerConfig(directApkInput, manifestInput, pageInput, hostsInput)
                        showServerConfigDialog = false
                    },
                    modifier = Modifier.testTag("save_update_server_btn")
                ) {
                    Text(s.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerConfigDialog = false }) {
                    Text(s.cancel)
                }
            }
        )
    }

    // Developer Manifest Schema & Signing Fingerprint Guide
    if (showManifestGuideDialog) {
        val sampleJson = remember(updateState.installedPackageName, updateState.installedCertSha256) {
            AppUpdateConstants.sampleManifestJson(
                packageName = updateState.installedPackageName.ifBlank { "com.aistudio.expensemanager.vktrnq" },
                signingCertSha256 = updateState.installedCertSha256.ifBlank { "<your-release-cert-sha256>" }
            )
        }
        AlertDialog(
            onDismissRequest = { showManifestGuideDialog = false },
            title = {
                Text(
                    if (isHi) "Google Drive अपडेट गाइड" else "Google Drive Update Guide",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (isHi) {
                            "सीधा डाउनलोड (बिना लॉगिन):\n" +
                                "1. नया साइन किया हुआ APK Google Drive पर अपलोड करें।\n" +
                                "2. शेयरिंग सेटिंग 'Anyone with the link – Viewer' करें।\n" +
                                "3. लिंक (https://drive.google.com/uc?export=download&id=FILE_ID या /file/d/FILE_ID/view) को 'Direct Google Drive APK Link' में पेस्ट करें।\n\n" +
                                "वैकल्पिक (ऑटो वर्ज़न चेक): नीचे दिया गया version.json भी Google Drive पर डाल सकते हैं।\n" +
                                "ध्यान दें: हर अपडेट उसी पैकेज नाम और साइनिंग कुंजी से साइन करें ताकि डेटा सुरक्षित रहे।"
                        } else {
                            "Direct Download (No Login):\n" +
                                "1. Upload your signed APK to Google Drive.\n" +
                                "2. Set sharing permission to 'Anyone with the link – Viewer'.\n" +
                                "3. Paste https://drive.google.com/uc?export=download&id=YOUR_FILE_ID (or any Drive file share link) into 'Direct Google Drive APK Link'.\n\n" +
                                "Optional (Auto Version Check): Upload the version.json template below to Drive as well.\n" +
                                "Always sign updates with the same package name and signing key below so user data is preserved."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Package: ${updateState.installedPackageName}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (updateState.installedCertSha256.isNotBlank()) {
                        Text(
                            "Cert SHA-256: ${UpdateUrlValidator.formatCertFingerprint(updateState.installedCertSha256)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = sampleJson,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    clipboard.setText(AnnotatedString(sampleJson))
                    onNotify(if (isHi) "मेनिफेस्ट टेम्पलेट कॉपी हो गया" else "Sample version.json copied")
                }) {
                    Text(if (isHi) "JSON कॉपी करें" else "Copy JSON")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManifestGuideDialog = false }) {
                    Text(s.close)
                }
            }
        )
    }
}
