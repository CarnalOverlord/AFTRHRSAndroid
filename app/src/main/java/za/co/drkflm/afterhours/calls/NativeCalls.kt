package za.co.aftrhrs.calls

import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.mutableStateOf
import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.*
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject
import za.co.aftrhrs.data.ApiClient
import za.co.aftrhrs.data.Network
import za.co.aftrhrs.data.str
import java.net.URI
import kotlin.coroutines.resume

/** Process-wide manager shared by the chat, FCM, Telecom and foreground service. */
object NativeCalls {
    private lateinit var context: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val current = mutableStateOf<CallUi?>(null)
    val busy = mutableStateOf(false)
    val notice = mutableStateOf<String?>(null)
    internal val media = mutableStateOf<CallMedia?>(null)
    private var memberId: String? = null
    private var socket: Socket? = null
    private var ready = false
    private var standardToken: String? = null
    private var registered: String? = null
    private var foreground = false
    private var signingOut = false
    private var summary: CallSummary? = null
    private var pendingAccepted: JSONObject? = null
    private val earlySignals = mutableListOf<JSONObject>()
    private var deadline: Job? = null
    private var heartbeat: Job? = null
    private var retry: Job? = null
    private var validateJob: Job? = null
    private var mediaReady = false
    private var videoAllowed = false
    private var cameraServiceReady = false
    private var generation = 0
    private val recentlyEnded = mutableMapOf<String, Long>()

    fun initialize(app: Context) { context = app.applicationContext; TelecomCalls.register(context) }

    fun foreground(member: String) {
        scope.launch {
            if (memberId != null && memberId != member) clearSession()
            signingOut = false
            memberId = member
            foreground = true
            connect()
            if (ready) registerPush() else if (socket?.connected() == true) registerReady()
        }
    }

    fun background() { scope.launch { foreground = false; if (current.value == null && !busy.value) disconnect() } }

    fun updatePushToken(token: String) { scope.launch { standardToken = token; if (ready) registerPush() } }

    fun logout() { scope.launch { signingOut = true; clearSession() } }

    private fun clearSession() {
        generation++
        memberId = null
        foreground = false
        reset()
        disconnect()
    }

    private fun disconnect() {
        ready = false; registered = null
        retry?.cancel(); retry = null
        val old = socket; socket = null
        old?.off(); old?.disconnect()
    }

    private fun connect() {
        if (socket != null || signingOut || !Network.cookieHeader().contains("ah_session=")) return
        val connection = runCatching {
            val options = IO.Options().apply {
                path = "/socket.io"
                transports = arrayOf("websocket")
                forceNew = true
                reconnection = false
                extraHeaders = mapOf("Cookie" to listOf(Network.cookieHeader()))
            }
            IO.socket(URI.create(ApiClient.ORIGIN), options)
        }.getOrNull() ?: return
        socket = connection
        connection.on(Socket.EVENT_CONNECT) { scope.launch { if (socket === connection) registerReady() } }
        connection.on(Socket.EVENT_CONNECT_ERROR) { scope.launch { if (socket === connection) disconnected() } }
        connection.on(Socket.EVENT_DISCONNECT) { scope.launch { if (socket === connection) disconnected() } }
        listOf("call:incoming", "call:accepted", "call:signal", "call:ended").forEach { event ->
            connection.on(event) { args ->
                val payload = args.firstOrNull() as? JSONObject ?: return@on
                scope.launch { if (socket === connection) receive(event, payload) }
            }
        }
        connection.connect()
    }

    private fun disconnected() {
        val hadCall = current.value != null
        disconnect()
        if (hadCall) { reset(); notice.value = "The call disconnected." }
        if (foreground && !signingOut) retry = scope.launch { delay(3000); connect() }
    }

    private suspend fun request(event: String, payload: JSONObject = JSONObject()): JSONObject {
        val connection = socket?.takeIf { it.connected() } ?: return JSONObject().put("code", "CALL_UNAVAILABLE")
        return withTimeoutOrNull(8000) {
            suspendCancellableCoroutine { continuation ->
                try {
                    connection.emit(event, payload, Ack { args ->
                        val result = args.firstOrNull() as? JSONObject ?: JSONObject()
                        if (continuation.isActive) continuation.resume(result)
                    })
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resume(JSONObject())
                }
            }
        } ?: JSONObject().put("code", "CALL_UNAVAILABLE")
    }

    private suspend fun registerReady() {
        val connection = socket ?: return
        val result = request("call:ready", JSONObject().put("version", 1))
        if (socket !== connection || signingOut) return
        ready = result.optBoolean("ok")
        if (ready) {
            result.optJSONObject("incoming")?.let { receive("call:incoming", it) }
            registerPush()
        }
    }

    private suspend fun registerPush() {
        val token = standardToken ?: return
        if (!ready || signingOut || registered == token) return
        val member = memberId ?: return
        val connection = socket ?: return
        val reply = request("call:register-push", JSONObject().put("deviceToken", token).put("callToken", token))
        if (reply.optBoolean("ok") && memberId == member && socket === connection && standardToken == token) registered = token
    }

    private suspend fun ensureReady(): Boolean {
        if (signingOut || !Network.cookieHeader().contains("ah_session=")) return false
        val sessionGeneration = generation
        if (memberId == null) {
            val user = runCatching { withTimeout(8000) { ApiClient.request("auth/me").jsonObject } }.getOrNull() ?: return false
            if (signingOut || generation != sessionGeneration) return false
            memberId = user.str("id").takeIf { it.isNotBlank() } ?: return false
        }
        connect()
        if (ready) return true
        if (socket?.connected() == true) { registerReady(); if (ready) return true }
        return withTimeoutOrNull(10000) {
            while (!ready && !signingOut && generation == sessionGeneration && socket != null) delay(100)
            ready && generation == sessionGeneration
        } == true
    }

    /** High-priority data FCM can start a cold process. It is only a hint,
     * never an authentication credential or permission to start media. */
    fun incomingPush(data: Map<String, String>) {
        val invite = CallInvite.parse(data) ?: return
        if (invite.expired()) return
        scope.launch {
            if (signingOut || !Network.cookieHeader().contains("ah_session=")) return@launch
            if (current.value?.invite?.id == invite.id) return@launch
            if (current.value != null || busy.value || recent(invite.id)) return@launch
            presentIncoming(invite)
            if (current.value?.invite?.id != invite.id) return@launch
            validateJob?.cancel()
            validateJob = scope.launch {
                val id = invite.id
                val ok = ensureReady()
                if (ok && summary?.id != id) registerReady()
                val confirmed = withTimeoutOrNull(6000) {
                    while (current.value?.invite?.id == id && summary?.id != id) delay(100)
                    summary?.id == id
                } == true
                if (current.value?.invite?.id == id && (!ok || !confirmed)) {
                    reset(); if (!foreground) disconnect()
                }
            }
        }
    }

    private fun recent(id: String): Boolean {
        val now = System.currentTimeMillis()
        recentlyEnded.entries.removeAll { now - it.value > 120000 }
        return recentlyEnded.containsKey(id)
    }

    private fun presentIncoming(invite: CallInvite) {
        current.value = CallUi(invite, CallStage.Incoming, incoming = true)
        scheduleDeadline(invite)
        if (!TelecomCalls.incoming(context, invite)) { reset(); return }
        // The ConnectionService's onShowIncomingCallUi publishes the notification.
    }

    /** Called by Telecom after admitting an incoming connection. */
    internal fun showIncoming(id: String) {
        scope.launch {
            val call = current.value ?: return@launch
            if (call.invite.id != id || call.stage != CallStage.Incoming) return@launch
            CallNotifications.post(context, call)
            CallForegroundService.start(context, id, capture = false, video = false)
            if (foreground) CallActivity.open(context, id)
        }
    }

    internal fun telecomRejected(id: String) { scope.launch { if (current.value?.invite?.id == id) end() } }

    fun invite(conversationId: String, mode: CallMode, cameraAllowed: Boolean) {
        if (current.value != null || busy.value) return
        busy.value = true
        notice.value = null
        scope.launch {
            val op = generation
            try {
                if (!ensureReady() || generation != op) { notice.value = "Calling is currently unavailable."; return@launch }
                val result = request("call:invite", JSONObject().put("conversationId", conversationId).put("mode", mode.wire))
                val call = CallSummary.parse(result.optJSONObject("call"))
                if (!result.optBoolean("ok") || call == null || call.callerId != memberId || generation != op) {
                    notice.value = errorText(result.optString("code")); return@launch
                }
                summary = call
                current.value = CallUi(call.invite(), CallStage.Ringing, incoming = false, speaker = mode == CallMode.Video)
                videoAllowed = cameraAllowed
                scheduleDeadline(call.invite())
                if (!TelecomCalls.outgoing(context, call.invite()) || !CallForegroundService.start(context, call.id, capture = true, video = cameraAllowed)) {
                    fail("Unable to start the call."); return@launch
                }
                // An unusually fast answer can arrive before the invite ACK.
                pendingAccepted?.let { if (mediaReady) accepted(it) }
            } finally { busy.value = false }
        }
    }

    fun answer(id: String, cameraAllowed: Boolean) {
        if (busy.value || current.value?.invite?.id != id || current.value?.stage != CallStage.Incoming) return
        busy.value = true
        scope.launch {
            try {
                val op = generation
                if (!ensureReady()) { fail("This call is no longer available."); return@launch }
                if (summary?.id != id) registerReady()
                val call = summary?.takeIf { it.id == id && it.recipientId == memberId && !it.invite().expired() }
                if (call == null || generation != op || current.value?.invite?.id != id) { fail("This call is no longer available."); return@launch }
                videoAllowed = cameraAllowed
                if (!CallForegroundService.start(context, id, capture = true, video = cameraAllowed)) { fail("Microphone access is not available."); return@launch }
                val started = withTimeoutOrNull(5000) {
                    while (!mediaReady && current.value?.invite?.id == id) delay(50)
                    mediaReady
                } == true
                if (!started || generation != op || current.value?.invite?.id != id) { fail("Unable to start call audio."); return@launch }
                val response = request("call:accept", JSONObject().put("callId", id))
                if (current.value?.invite?.id != id || generation != op) return@launch
                if (!response.optBoolean("ok")) { fail(errorText(response.optString("code"))); return@launch }
                accepted(response)
            } finally { busy.value = false }
        }
    }

    internal fun serviceReady(id: String, capture: Boolean, video: Boolean) {
        scope.launch {
            if (current.value?.invite?.id != id) return@launch
            cameraServiceReady = video
            media.value?.setVideoAllowed(videoAllowed && cameraServiceReady)
            if (capture) {
                mediaReady = true
                pendingAccepted?.let { accepted(it) }
            }
        }
    }

    internal fun serviceFailed(id: String) {
        scope.launch { if (current.value?.invite?.id == id) fail("Unable to keep this call active.") }
    }

    private fun receive(event: String, payload: JSONObject) {
        when (event) {
            "call:incoming" -> {
                val call = CallSummary.parse(payload) ?: return
                if (call.recipientId != memberId || recent(call.id)) return
                if (current.value?.invite?.id == call.id) { summary = call; return }
                if (current.value != null || busy.value) return
                summary = call
                presentIncoming(call.invite())
            }
            "call:accepted" -> {
                val call = CallSummary.parse(payload.optJSONObject("call")) ?: return
                if (call.callerId != memberId) return
                if (current.value?.invite?.id == call.id && mediaReady) accepted(payload)
                else if (busy.value || current.value?.invite?.id == call.id) pendingAccepted = payload
            }
            "call:signal" -> {
                if (payload.optString("callId") != current.value?.invite?.id) return
                val client = media.value
                if (client != null) client.receive(payload, summary?.callerId == memberId)
                else if (earlySignals.size < 128) earlySignals += payload
            }
            "call:ended" -> {
                if (payload.optString("callId") != current.value?.invite?.id) return
                val reason = payload.optString("reason")
                reset(reason)
                notice.value = when (reason) {
                    "declined" -> "Your call was declined."
                    "timeout" -> "No answer."
                    "not_allowed" -> "This call is no longer permitted."
                    "disconnected" -> "The call disconnected."
                    else -> null
                }
                if (!foreground) disconnect()
            }
        }
    }

    private fun accepted(payload: JSONObject) {
        val call = CallSummary.parse(payload.optJSONObject("call")) ?: return
        val state = current.value ?: return
        if (call.id != state.invite.id || !mediaReady || media.value != null ||
            state.stage !in listOf(CallStage.Incoming, CallStage.Ringing)) return
        val relay = relayServers(payload)
        if (relay == null) { scope.launch { fail("The private call relay is unavailable.") }; return }
        pendingAccepted = null
        summary = call
        current.value = state.copy(invite = call.invite(), stage = CallStage.Connecting)
        CallNotifications.post(context, current.value!!)
        scheduleDeadline(call.invite(), connecting = true)
        val client = runCatching {
            CallMedia(context, signal = { packet ->
                scope.launch {
                    if (current.value?.invite?.id != call.id) return@launch
                    val reply = request("call:signal", packet.put("callId", call.id))
                    if (current.value?.invite?.id == call.id && !reply.optBoolean("ok")) fail("The call connection failed.")
                }
            }, connected = {
                if (current.value?.invite?.id == call.id) {
                    current.value = current.value?.copy(stage = CallStage.Connected)
                    TelecomCalls.active(call.id)
                    current.value?.let { CallNotifications.post(context, it) }
                    scheduleDeadline(call.invite())
                }
            }, failed = { scope.launch { if (current.value?.invite?.id == call.id) fail("The call connection failed.") } })
        }.getOrNull()
        if (client == null) { scope.launch { fail("Unable to start call media.") }; return }
        media.value = client
        if (!runCatching { client.prepare(relay, call.mode, videoAllowed && cameraServiceReady) }.getOrDefault(false)) {
            scope.launch { fail("Unable to start call media.") }; return
        }
        setSpeaker(state.speaker)
        earlySignals.toList().also { earlySignals.clear() }.forEach { client.receive(it, call.callerId == memberId) }
        if (call.callerId == memberId) client.offer()
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (current.value?.invite?.id == call.id) {
                delay(10000)
                if (current.value?.invite?.id != call.id) break
                if (!request("call:heartbeat", JSONObject().put("callId", call.id)).optBoolean("ok")) {
                    if (current.value?.invite?.id == call.id) fail("The call disconnected.")
                    break
                }
            }
        }
    }

    fun setVideoAllowed(allowed: Boolean) { videoAllowed = allowed; media.value?.setVideoAllowed(allowed && cameraServiceReady) }
    fun toggleMute() { current.value?.let { val muted = !it.muted; current.value = it.copy(muted = muted); media.value?.setMuted(muted) } }
    fun setSpeaker(enabled: Boolean) {
        current.value?.let { current.value = it.copy(speaker = enabled); TelecomCalls.speaker(it.invite.id, enabled) }
    }
    internal fun systemAudio(muted: Boolean) { current.value?.let { current.value = it.copy(muted = muted); media.value?.setMuted(muted) } }

    fun hangUp(id: String) { scope.launch { if (current.value?.invite?.id == id) end() } }

    private suspend fun end() {
        val id = current.value?.invite?.id ?: return
        val confirmed = summary?.id == id
        // Decline early as well: the server permits recipient cancellation on
        // an authenticated socket even before selection of an answering device.
        if (!confirmed && !ready) ensureReady()
        if (current.value?.invite?.id != id) return
        reset()
        scope.launch { request("call:end", JSONObject().put("callId", id)); if (!foreground && current.value == null) disconnect() }
    }

    private suspend fun fail(message: String) { end(); notice.value = message }

    private fun scheduleDeadline(invite: CallInvite, connecting: Boolean = false) {
        deadline?.cancel()
        val left = (invite.expiresAt - System.currentTimeMillis()).coerceAtLeast(0)
        deadline = scope.launch {
            delay(if (connecting) left.coerceAtMost(30000) else left)
            if (current.value?.invite?.id == invite.id) fail(if (connecting) "Unable to connect the call." else "The call ended.")
        }
    }

    private fun reset(reason: String = "ended") {
        generation++
        val id = current.value?.invite?.id
        deadline?.cancel(); deadline = null
        heartbeat?.cancel(); heartbeat = null
        validateJob?.cancel(); validateJob = null
        current.value = null; busy.value = false
        summary = null; pendingAccepted = null; earlySignals.clear(); mediaReady = false; videoAllowed = false; cameraServiceReady = false
        val client = media.value; media.value = null; client?.close()
        if (id != null) {
            recentlyEnded[id] = System.currentTimeMillis()
            TelecomCalls.finish(id, reason)
            CallNotifications.cancel(context)
            CallForegroundService.stop(context)
        }
    }

    private fun errorText(code: String) = when (code) {
        "CALL_NOT_ALLOWED" -> "Both members need Premium, an accepted conversation, and messaging enabled."
        "BUSY" -> "This member is busy on another call."
        "RATE_LIMITED" -> "Please wait before making another call."
        "CALL_NOT_FOUND" -> "This call is no longer available."
        else -> "Calling is currently unavailable. Please try again."
    }
}
