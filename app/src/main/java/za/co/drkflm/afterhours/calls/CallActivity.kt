package za.co.aftrhrs.calls

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import livekit.org.webrtc.SurfaceViewRenderer
import livekit.org.webrtc.VideoTrack
import za.co.aftrhrs.ui.AftrhrsTheme

class CallActivity : FragmentActivity() {
    private var action by mutableStateOf<Intent?>(null)
    private var callScreenVisible by mutableStateOf(false)
    private var videoAuthorized by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private fun locked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private fun allowed(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    private fun authenticateVideo(success: () -> Unit) {
        if (locked()) { error = "Unlock your phone to enable video."; return }
        if (!getSharedPreferences("MainActivity", MODE_PRIVATE).getBoolean("app_lock", false)) { success(); return }
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { error = "Unlock AFTRHRS using your device security first."; return }
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { success() }
            override fun onAuthenticationError(code: Int, message: CharSequence) { error = message.toString() }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("AFTRHRS").setSubtitle("Unlock video call").setAllowedAuthenticators(auth).build())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        action = intent
        setContent { AftrhrsTheme { CallScreen() } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); action = intent }
    override fun onResume() { super.onResume(); callScreenVisible = true }
    override fun onPause() { callScreenVisible = false; videoAuthorized = false; NativeCalls.setVideoAllowed(false); super.onPause() }

    @Composable private fun CallScreen() {
        val call = NativeCalls.current.value
        val busy = NativeCalls.busy.value
        val media = NativeCalls.media.value
        var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
        var cameraPending by remember { mutableStateOf(false) }
        var started by remember { mutableStateOf(false) }
        var seen by remember { mutableStateOf(false) }
        val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val operation = pending; pending = null
            if (granted) operation?.invoke() else error = "Microphone permission is required to call."
        }
        val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            cameraPending = false
            if (granted) videoAuthorized = true else error = "Camera permission was not granted. You can continue with audio."
        }
        fun withMic(operation: () -> Unit) {
            if (allowed(Manifest.permission.RECORD_AUDIO)) operation()
            else if (locked()) error = "Unlock your phone to grant microphone access."
            else { pending = operation; mic.launch(Manifest.permission.RECORD_AUDIO) }
        }
        fun answer(id: String) = withMic { NativeCalls.answer(id, false) }
        LaunchedEffect(action, call?.invite?.id) {
            val request = action ?: return@LaunchedEffect
            val conversation = request.getStringExtra("conversationId")
            if (conversation != null) {
                action = null; started = true
                val mode = CallMode.parse(request.getStringExtra("mode")) ?: return@LaunchedEffect
                withMic { NativeCalls.invite(conversation, mode, false) }
            } else if (request.getBooleanExtra("answer", false) && call != null && call.invite.id == request.getStringExtra("callId")) {
                action = null; answer(call.invite.id)
            }
        }
        LaunchedEffect(call, busy) { if (call != null) seen = true else if (seen && !busy && NativeCalls.notice.value == null) finish() }
        val videoStage = call != null && call.invite.mode == CallMode.Video && call.stage in listOf(CallStage.Connecting, CallStage.Connected)
        val showVideo = videoStage && callScreenVisible && videoAuthorized && !locked()
        LaunchedEffect(showVideo, call?.invite?.id) {
            if (showVideo && allowed(Manifest.permission.CAMERA) && call != null) {
                NativeCalls.setVideoAllowed(true)
                if (!CallForegroundService.start(this@CallActivity, call.invite.id, true, true)) { NativeCalls.setVideoAllowed(false); error = "Camera access unavailable." }
            } else NativeCalls.setVideoAllowed(false)
        }
        BackHandler { finish() }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(call?.invite?.mode?.title ?: "AFTRHRS call", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text(when (call?.stage) {
                    CallStage.Incoming -> "Incoming call from an AFTRHRS member"
                    CallStage.Ringing -> "Ringing…"
                    CallStage.Connecting -> "Connecting privately…"
                    CallStage.Connected -> "Connected"
                    null -> if (busy || (started && pending != null)) "Preparing call…" else NativeCalls.notice.value ?: "No active call"
                })
                if (showVideo && media != null) {
                    media.remoteTrack.value?.let { track -> VideoSurface(media, track, false, Modifier.fillMaxWidth().weight(1f)) }
                    media.localTrack.value?.let { track -> VideoSurface(media, track, true, Modifier.width(130.dp).height(170.dp)) }
                }
                (error ?: NativeCalls.notice.value)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
                Spacer(Modifier.height(24.dp))
                if (call?.stage == CallStage.Incoming) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { NativeCalls.hangUp(call.invite.id); finish() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Decline") }
                        Button(enabled = !busy, onClick = { answer(call.invite.id) }) { Text("Answer") }
                    }
                } else if (call != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = NativeCalls::toggleMute) { Text(if (call.muted) "Unmute" else "Mute") }
                        OutlinedButton(onClick = { NativeCalls.setSpeaker(!call.speaker) }) { Text(if (call.speaker) "Earpiece" else "Speaker") }
                    }
                    if (videoStage) OutlinedButton(enabled = !cameraPending, onClick = {
                        if (videoAuthorized) videoAuthorized = false
                        else authenticateVideo {
                            if (allowed(Manifest.permission.CAMERA)) videoAuthorized = true
                            else { cameraPending = true; camera.launch(Manifest.permission.CAMERA) }
                        }
                    }) { Text(if (videoAuthorized) "Turn video off" else "Enable video") }
                    Button(onClick = { NativeCalls.hangUp(call.invite.id); finish() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("End call") }
                    TextButton(onClick = { finish() }) { Text("Minimize") }
                } else if (!busy) TextButton(onClick = { finish() }) { Text("Close") }
            }
        }
    }
    @Composable private fun VideoSurface(media: CallMedia, track: VideoTrack, mirror: Boolean, modifier: Modifier) {
        key(track) {
            AndroidView(factory = { context -> SurfaceViewRenderer(context).apply {
                init(media.egl.eglBaseContext, null); setMirror(mirror); track.addSink(this)
            } }, modifier = modifier, onReset = null, onRelease = { view -> runCatching { track.removeSink(view) }; view.release() }, update = {})
        }
    }
    companion object {
        internal fun intent(context: Context, id: String, answer: Boolean) = Intent(context, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("callId", id).putExtra("answer", answer)
        fun open(context: Context, id: String, answer: Boolean = false) { runCatching { context.startActivity(intent(context, id, answer)) } }
        fun outgoing(context: Context, conversationId: String, mode: CallMode) {
            context.startActivity(Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("conversationId", conversationId).putExtra("mode", mode.wire))
        }
    }
}
