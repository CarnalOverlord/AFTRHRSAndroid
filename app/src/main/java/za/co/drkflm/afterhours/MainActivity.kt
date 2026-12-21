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
import za.co.aftrhrs.calls.NativeCalls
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        // Protect every screen, including media viewers and the recent-apps preview,
        // from standard Android screenshots, recordings, and non-secure displays.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lockEnabled = getPreferences(MODE_PRIVATE).getBoolean("app_lock", false)
        locked = lockEnabled
        pushIntent = intent
        setContent {
            AftrhrsTheme {
                val vm: AppViewModel = viewModel()
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(vm, lifecycleOwner, vm.phase.value) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> if (vm.phase.value == SessionPhase.SignedIn) { vm.startEntitlementMonitoring(); if (vm.canEnter) vm.user.value?.str("id")?.takeIf { it.isNotBlank() }?.let(NativeCalls::foreground) }
                            Lifecycle.Event.ON_STOP -> { vm.stopEntitlementMonitoring(); NativeCalls.background() }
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
                LaunchedEffect(vm.phase.value, vm.user.value?.str("id"), vm.canEnter, vm.entitlements.value, vm.user.value?.objectOrNull("preference")) {
                    if (vm.phase.value == SessionPhase.SignedIn && vm.canEnter && isForeground) vm.user.value?.str("id")?.takeIf { it.isNotBlank() }?.let(NativeCalls::foreground)
                    else if (vm.phase.value == SessionPhase.SignedOut) NativeCalls.logout()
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
                AftrhrsRoot(vm, locked, authenticating, authError, lockEnabled,
                    unlock = ::authenticateUnlock,
                    setLock = { enabled -> authenticate("${if (enabled) "Turn on" else "Turn off"} App Lock") { lockEnabled = enabled; locked = false; getPreferences(MODE_PRIVATE).edit().putBoolean("app_lock", enabled).apply() } })
            }
        }
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);pushIntent=intent}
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
