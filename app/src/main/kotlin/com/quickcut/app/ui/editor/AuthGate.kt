package com.quickcut.app.ui.editor

import com.quickcut.app.R
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity


/**
 * Asks the owner to prove it is them: fingerprint, or the phone's own PIN / pattern. Returns a function that runs
 * [onOk] or [onFail]. A phone with no lock at all has nothing to ask, so it goes ahead.
 */
@Composable
fun rememberAuthGate(): (onOk: () -> Unit, onFail: () -> Unit) -> Unit {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    var pending by remember { mutableStateOf<Pair<() -> Unit, () -> Unit>?>(null) }
    val credential = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val waiting = pending
        pending = null
        if (result.resultCode == Activity.RESULT_OK) waiting?.first?.invoke() else waiting?.second?.invoke()
    }
    return { onOk, onFail ->
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val authenticators = if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_WEAK or DEVICE_CREDENTIAL else BIOMETRIC_WEAK
        when {
            activity == null || !keyguard.isDeviceSecure -> onOk()
            BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS -> {
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(context.getString(R.string.auth_title)).setSubtitle(context.getString(R.string.auth_reason)).setAllowedAuthenticators(authenticators)
                    .apply { if (Build.VERSION.SDK_INT < 30) setNegativeButtonText(context.getString(R.string.cancel)) }
                    .build()
                BiometricPrompt(
                    activity, ContextCompat.getMainExecutor(context),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail()
                    },
                ).authenticate(info)
            }
            else -> {
                // No fingerprint on this phone: ask for its PIN or pattern instead.
                val intent = keyguard.createConfirmDeviceCredentialIntent(context.getString(R.string.auth_title), context.getString(R.string.auth_reason))
                if (intent == null) onOk() else {
                    pending = onOk to onFail
                    credential.launch(intent)
                }
            }
        }
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<FragmentActivity>().firstOrNull()
