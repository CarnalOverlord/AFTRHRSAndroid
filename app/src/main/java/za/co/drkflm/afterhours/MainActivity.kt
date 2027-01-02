package za.co.aftrhrs

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import za.co.aftrhrs.push.PushNotifications
import za.co.aftrhrs.data.str
import za.co.aftrhrs.data.objectOrNull
import za.co.aftrhrs.ui.*

class MainActivity : FragmentActivity() {
    companion object {
        @Volatile var isForeground: Boolean = false
            private set
    }

    private var locked by mutableStateOf(false)
    private var lockEnabled by mutableStateOf(false)
    private var authenticating by mutableStateOf(false)
    private var authError by mutableStateOf<String?>(null)
    private var pushIntent by mutableStateOf<Intent?>(null)
    private var appleCallbackUri by mutableStateOf<android.net.Uri?>(null)
    private var googleCallbackUri by mutableStateOf<android.net.Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Protect every screen, including media viewers and the recent-apps preview,
        // from standard Android screenshots, recordings, and non-secure displays.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lockEnabled = getPreferences(MODE_PRIVATE).getBoolean("app_lock", false)
        locked = lockEnabled
        pushIntent = intent
        appleCallbackUri = intent.data?.takeIf(::isAppleCallback)
        googleCallbackUri = intent.data?.takeIf(::isGoogleCallback)
        setContent {
            AftrhrsTheme {
                val vm: AppViewModel = viewModel()
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(vm, lifecycleOwner, vm.phase.value) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> if (vm.phase.value == SessionPhase.SignedIn) vm.startEntitlementMonitoring()
                            Lifecycle.Event.ON_STOP -> vm.stopEntitlementMonitoring()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    if (vm.phase.value == SessionPhase.SignedIn &&
                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        vm.startEntitlementMonitoring()
                    }
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        vm.stopEntitlementMonitoring()
                    }
                }
                val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(vm.phase.value) {
                    if (vm.phase.value == SessionPhase.SignedIn && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                LaunchedEffect(pushIntent,vm.phase.value){
                    if(vm.phase.value==SessionPhase.SignedIn){pushIntent?.let{vm.routePush(it.getStringExtra("conversationId"),it.getStringExtra("groupId"));pushIntent=null}}
                }
                LaunchedEffect(appleCallbackUri,vm.phase.value) {
                    val callback = appleCallbackUri ?: return@LaunchedEffect
                    if (vm.phase.value == SessionPhase.Loading) return@LaunchedEffect
                    appleCallbackUri = null
                    val state = callback.getQueryParameter("state")
                    when (callback.getQueryParameter("error")) {
                        "cancelled" -> vm.cancelAppleSignIn()
                        null -> if (state.isNullOrBlank()) vm.error.value = "Apple sign-in did not return its state. Please try again." else vm.completeAppleWebSignIn(state)
                        else -> vm.error.value = "Apple sign-in could not be completed. Please try again."
                    }
                }
                LaunchedEffect(googleCallbackUri,vm.phase.value) {
                    val callback = googleCallbackUri ?: return@LaunchedEffect
                    if (vm.phase.value == SessionPhase.Loading) return@LaunchedEffect
                    googleCallbackUri = null
                    val state = callback.getQueryParameter("state")
                    when (callback.getQueryParameter("error")) {
                        "cancelled" -> vm.cancelGoogleSignIn()
                        null -> if (state.isNullOrBlank()) vm.error.value = "Google sign-in did not return its state. Please try again." else vm.completeGoogleSignIn(state)
                        else -> { vm.cancelGoogleSignIn(); vm.error.value = "Google sign-in could not be completed. Please try again." }
                    }
                }
                AftrhrsRoot(vm, locked, authenticating, authError, lockEnabled,
                    unlock = ::authenticateUnlock,
                    setLock = { enabled -> authenticate("${if (enabled) "Turn on" else "Turn off"} App Lock") { lockEnabled = enabled; locked = false; getPreferences(MODE_PRIVATE).edit { putBoolean("app_lock", enabled) } } })
            }
        }
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);pushIntent=intent;appleCallbackUri=intent.data?.takeIf(::isAppleCallback);googleCallbackUri=intent.data?.takeIf(::isGoogleCallback)}
    override fun onStop() { isForeground = false; super.onStop(); if (lockEnabled && !isChangingConfigurations) locked = true }
    override fun onStart() { super.onStart(); isForeground = true; PushNotifications.clearDelivered(this); if (locked) authenticateUnlock() }
    private fun authenticateUnlock() = authenticate("Unlock AFTRHRS") { locked = false }
    private fun authenticate(reason: String, success: () -> Unit) {
        if (authenticating) return
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) { authError = "Set up a screen lock or biometrics in Android Settings first."; return }
        authenticating = true; authError = null
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { authenticating = false; success() }
            override fun onAuthenticationError(code: Int, message: CharSequence) { authenticating = false; if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON) authError = message.toString() }
            override fun onAuthenticationFailed() { authError = "Authentication was not successful." }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("AFTRHRS").setSubtitle(reason).setAllowedAuthenticators(authenticators).build())
    }
}

private fun isAppleCallback(uri: android.net.Uri): Boolean =
    uri.scheme == "aftrhrs" && uri.host == "auth" && uri.path == "/apple/callback"
private fun isGoogleCallback(uri: android.net.Uri): Boolean =
    uri.scheme == "aftrhrs" && uri.host == "auth" && uri.path == "/google/callback"
