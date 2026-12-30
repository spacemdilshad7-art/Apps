package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricStatus
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.LocalFinanceColors

@Composable
fun PinLockScreen(
    pinLength: Int,
    biometricEnabled: Boolean,
    allowDeviceCredential: Boolean,
    biometricEnrollmentChanged: Boolean,
    onSubmitPin: (String) -> Boolean,
    onBiometricUnlocked: () -> Unit
) {
    val s = LocalStrings.current
    val finance = LocalFinanceColors.current
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var bioError by remember { mutableStateOf<String?>(null) }

    val biometricAvailable = remember(context, allowDeviceCredential) {
        BiometricAuthHelper.checkStatus(context, allowDeviceCredential) == BiometricStatus.AVAILABLE
    }
    val canOfferBiometric = biometricEnabled && !biometricEnrollmentChanged && biometricAvailable && activity != null

    fun triggerBiometric() {
        val act = activity ?: return
        bioError = null
        BiometricAuthHelper.authenticate(
            activity = act,
            title = if (s.isHindi) "Expense Manager अनलॉक करें" else "Unlock Expense Manager",
            subtitle = if (s.isHindi) "फिंगरप्रिंट या बायोमेट्रिक का उपयोग करें" else "Use Fingerprint or Face to unlock",
            negativeButtonText = if (s.isHindi) "पिन का उपयोग करें" else "Use PIN",
            allowDeviceCredential = allowDeviceCredential,
            onSuccess = onBiometricUnlocked,
            onFallbackToPin = { /* Stay on PIN pad */ },
            onError = { msg -> bioError = msg }
        )
    }

    LaunchedEffect(canOfferBiometric) {
        if (canOfferBiometric) triggerBiometric()
    }

    fun pressDigit(d: String) {
        if (entered.length < pinLength) {
            entered += d
            error = false
            if (entered.length == pinLength) {
                val ok = onSubmitPin(entered)
                if (!ok) {
                    error = true
                    entered = ""
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (canOfferBiometric) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                contentDescription = s.pinLock,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = s.appName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                biometricEnrollmentChanged -> if (s.isHindi) "फिंगरप्रिंट बदल गया है। पहले पिन दर्ज करें।" else "Fingerprint changed. Verify PIN to continue."
                error -> s.wrongPin
                bioError != null -> bioError!!
                else -> s.enterPinTitle
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (error || biometricEnrollmentChanged) MaterialTheme.colorScheme.error else finance.mutedText,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(pinLength) { idx ->
                val filled = idx < entered.length
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                error -> MaterialTheme.colorScheme.error
                                filled -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                )
            }
        }
        Spacer(Modifier.height(28.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(if (canOfferBiometric) "BIO" else "", "0", "DEL")
        )
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    row.forEach { key ->
                        when (key) {
                            "" -> Spacer(Modifier.size(68.dp))
                            "BIO" -> Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .size(68.dp)
                                    .testTag("pin_fingerprint_btn")
                                    .clickable { triggerBiometric() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Fingerprint,
                                        contentDescription = "Unlock with Fingerprint",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                            "DEL" -> Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clickable {
                                        if (entered.isNotEmpty()) {
                                            entered = entered.dropLast(1)
                                            error = false
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = "Delete",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            else -> Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .size(68.dp)
                                    .testTag("pin_key_$key")
                                    .clickable { pressDigit(key) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = key,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (canOfferBiometric) {
            Spacer(Modifier.height(22.dp))
            OutlinedButton(onClick = { triggerBiometric() }) {
                Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (s.isHindi) "फिंगरप्रिंट से अनलॉक करें" else "Unlock with Fingerprint")
            }
        }
    }
}
