package za.co.aftrhrs.calls

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import livekit.org.webrtc.*
import org.json.JSONObject

/** A fresh peer connection per accepted call. No capture while ringing. */
internal class CallMedia(
    private val context: Context,
    private val signal: (JSONObject) -> Unit,
    private val connected: () -> Unit,
    private val failed: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    val egl: EglBase = EglBase.create()
    private val factory: PeerConnectionFactory
    private var peer: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var captureRunning = false
    private var remoteSdp = false
    private var settingRemoteSdp = false
    private var stopped = false
    private val candidates = mutableListOf<IceCandidate>()
    val localTrack = mutableStateOf<VideoTrack?>(null)
    val remoteTrack = mutableStateOf<VideoTrack?>(null)

    init {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions())
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    private fun main(block: () -> Unit) { handler.post { if (!stopped) block() } }

    fun prepare(servers: List<RelayServer>, mode: CallMode, videoAllowed: Boolean): Boolean {
        val ice = servers.map { PeerConnection.IceServer.builder(it.urls).setUsername(it.username).setPassword(it.credential).createIceServer() }
        val config = PeerConnection.RTCConfiguration(ice).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            iceTransportsType = PeerConnection.IceTransportsType.RELAY
        }
        peer = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                main {
                    when (state) {
                        PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> connected()
                        PeerConnection.IceConnectionState.FAILED, PeerConnection.IceConnectionState.CLOSED -> failed()
                        else -> Unit
                    }
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
            override fun onIceCandidate(candidate: IceCandidate) {
                val safe = relayCandidate(candidate.sdp) ?: return
                main { signal(JSONObject().put("type", "ice").put("candidate", safe)
                    .put("sdpMid", candidate.sdpMid ?: JSONObject.NULL).put("sdpMLineIndex", candidate.sdpMLineIndex)) }
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
            override fun onAddStream(stream: MediaStream) { main { remoteTrack.value = stream.videoTracks.firstOrNull() } }
            override fun onRemoveStream(stream: MediaStream) = Unit
            override fun onDataChannel(channel: DataChannel) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
                main { (receiver.track() as? VideoTrack)?.let { remoteTrack.value = it } }
            }
            override fun onTrack(transceiver: RtpTransceiver) {
                main { (transceiver.receiver.track() as? VideoTrack)?.let { remoteTrack.value = it } }
            }
        }) ?: return false
        audioSource = factory.createAudioSource(MediaConstraints())
        audioTrack = factory.createAudioTrack("aftrhrs-audio", audioSource)
        peer?.addTrack(audioTrack, listOf("aftrhrs"))
        if (mode == CallMode.Video) {
            videoSource = factory.createVideoSource(false)
            localTrack.value = factory.createVideoTrack("aftrhrs-video", videoSource).apply { setEnabled(false) }
            peer?.addTrack(localTrack.value, listOf("aftrhrs"))
            setVideoAllowed(videoAllowed)
        }
        return true
    }

    fun setVideoAllowed(allowed: Boolean) {
        if (stopped || localTrack.value == null) return
        if (allowed && !captureRunning) {
            captureRunning = runCatching {
                if (capturer == null) {
                    val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator(false)
                    val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                        ?: enumerator.deviceNames.firstOrNull() ?: error("Camera unavailable")
                    val camera = enumerator.createCapturer(name, null) ?: error("Camera unavailable")
                    helper = SurfaceTextureHelper.create("AFTRHRS-call-camera", egl.eglBaseContext)
                    camera.initialize(helper, context, videoSource?.capturerObserver)
                    capturer = camera
                }
                capturer?.startCapture(640, 480, 24)
                true
            }.getOrDefault(false)
        } else if (!allowed && captureRunning) {
            runCatching { capturer?.stopCapture() }
            captureRunning = false
        }
        localTrack.value?.setEnabled(allowed && captureRunning)
    }

    fun setMuted(muted: Boolean) { audioTrack?.setEnabled(!muted) }

    private open class SdpCallback : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String) = Unit
        override fun onSetFailure(error: String) = Unit
    }
    fun offer() = description(true)
    private fun description(offer: Boolean) {
        val connection = peer ?: return
        val observer = object : SdpCallback() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                main {
                    connection.setLocalDescription(object : SdpCallback() {
                        override fun onSetSuccess() { main { signal(JSONObject().put("type", if (offer) "offer" else "answer").put("sdp", privateSdp(sdp.description))) } }
                        override fun onSetFailure(error: String) { main(failed) }
                    }, sdp)
                }
            }
            override fun onCreateFailure(error: String) { main(failed) }
        }
        if (offer) connection.createOffer(observer, MediaConstraints()) else connection.createAnswer(observer, MediaConstraints())
    }

    fun receive(payload: JSONObject, caller: Boolean) {
        val connection = peer ?: return
        when (val type = payload.optString("type")) {
            "ice" -> {
                val candidate = relayCandidate(payload.optString("candidate")) ?: return
                val ice = IceCandidate(if (payload.isNull("sdpMid")) null else payload.optString("sdpMid"), payload.optInt("sdpMLineIndex"), candidate)
                if (remoteSdp) connection.addIceCandidate(ice) else if (candidates.size < 128) candidates += ice
            }
            "offer", "answer" -> {
                if (remoteSdp || settingRemoteSdp || (caller && type != "answer") || (!caller && type != "offer")) return
                val sdp = payload.optString("sdp").takeIf { it.isNotBlank() } ?: return
                settingRemoteSdp = true
                connection.setRemoteDescription(object : SdpCallback() {
                    override fun onSetSuccess() { main {
                        remoteSdp = true
                        settingRemoteSdp = false
                        candidates.forEach { connection.addIceCandidate(it) }; candidates.clear()
                        if (type == "offer") description(false)
                    } }
                    override fun onSetFailure(error: String) { main(failed) }
                }, SessionDescription(if (type == "offer") SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER, sdp))
            }
        }
    }

    fun close() {
        if (stopped) return
        setVideoAllowed(false)
        stopped = true
        audioTrack?.setEnabled(false)
        runCatching { capturer?.dispose() }; capturer = null
        runCatching { helper?.dispose() }; helper = null
        runCatching { peer?.close() }; runCatching { peer?.dispose() }; peer = null
        remoteTrack.value = null
        localTrack.value?.let { runCatching { it.dispose() } }; localTrack.value = null
        runCatching { audioTrack?.dispose() }; audioTrack = null
        runCatching { videoSource?.dispose() }; videoSource = null
        runCatching { audioSource?.dispose() }; audioSource = null
        runCatching { factory.dispose() }
        // The UI releases its renderers as the state clears; EGL is released
        // on the next frame to avoid freeing their shared context prematurely.
        handler.postDelayed({ runCatching { egl.release() } }, 300)
        candidates.clear()
    }
}
