package za.co.aftrhrs

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.http.HttpMethod
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.serialization.json.*
import za.co.aftrhrs.data.*
import za.co.aftrhrs.push.PushNotifications

enum class SessionPhase { Loading, SignedOut, SignedIn }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    var phase = androidx.compose.runtime.mutableStateOf(SessionPhase.Loading); private set
    var user = androidx.compose.runtime.mutableStateOf<JsonObject?>(null); private set
    var entitlements = androidx.compose.runtime.mutableStateOf<JsonObject?>(null); private set
    var error = androidx.compose.runtime.mutableStateOf<String?>(null)
    var unread = androidx.compose.runtime.mutableIntStateOf(0); private set
    var pendingConversation = androidx.compose.runtime.mutableStateOf<String?>(null)
    var pendingGroup = androidx.compose.runtime.mutableStateOf<String?>(null)

    val canEnter: Boolean get() {
        val u = user.value ?: return false
        // The backend is authoritative for liveness rollout and exemptions,
        // including staff and grandfathered ID-verified accounts.
        if (u.str("role") in listOf("ADMIN", "SUPER_ADMIN", "MODERATOR")) return true
        val required = u["livenessRequired"]?.jsonPrimitive?.booleanOrNull
        if (required == false) return true
        // Fail closed if the backend did not provide an explicit policy decision.
        val profile = u.objectOrNull("profile")
        val profileComplete = u["profileComplete"]?.jsonPrimitive?.booleanOrNull
            ?: !profile?.str("displayName").isNullOrBlank()
        return profileComplete && u.str("liveness") == "PASSED"
    }

    private val refreshMutex = Mutex()
    private var sessionGeneration = 0L
    private var entitlementMonitor: Job? = null
    private var entitlementSocket: Socket? = null
    fun startEntitlementMonitoring() {
        if (entitlementMonitor != null) return
        entitlementMonitor = viewModelScope.launch {
            if (phase.value == SessionPhase.SignedIn) runCatching { refresh() }
            while (true) {
                delay(30_000)
                if (phase.value == SessionPhase.SignedIn) runCatching { refresh() }
            }
        }
        if (phase.value == SessionPhase.SignedIn) {
            runCatching {
                val options = IO.Options().apply {
                    path = "/socket.io"
                    reconnection = true
                    extraHeaders = mapOf("Cookie" to listOf(Network.cookieHeader()))
                }
                IO.socket(ApiClient.ORIGIN, options).also { socket ->
                    entitlementSocket = socket
                    socket.on("subscription:changed") {
                        viewModelScope.launch { if (phase.value == SessionPhase.SignedIn) runCatching { refresh() } }
                    }
                    socket.on(Socket.EVENT_CONNECT) {
                        viewModelScope.launch { if (phase.value == SessionPhase.SignedIn) runCatching { refresh() } }
                    }
                    socket.connect()
                }
            }
        }
    }
    fun stopEntitlementMonitoring() {
        entitlementMonitor?.cancel()
        entitlementMonitor = null
        entitlementSocket?.off()
        entitlementSocket?.disconnect()
        entitlementSocket = null
    }
    override fun onCleared() {
        stopEntitlementMonitoring()
        super.onCleared()
    }

    init {
        ApiClient.onAuthenticationExpired = {
            viewModelScope.launch(Dispatchers.Main.immediate) { invalidateSession() }
        }
        restore()
    }

    private fun invalidateSession() {
        za.co.aftrhrs.calls.NativeCalls.logout()
        if (phase.value != SessionPhase.SignedIn && user.value == null) return
        sessionGeneration++
        stopEntitlementMonitoring()
        Presence.disconnect()
        Network.clearSessionCookie()
        user.value = null
        entitlements.value = null
        unread.intValue = 0
        phase.value = SessionPhase.SignedOut
        error.value = "Your session is no longer active. Please sign in again. If you cannot access your account, contact AFTRHRS Support."
    }
    fun restore() = viewModelScope.launch {
        runCatching { refresh() }.onSuccess { phase.value = SessionPhase.SignedIn; reportPlatformVisit(); refreshUnread(); runCatching { PushNotifications.register() } }
            .onFailure { phase.value = SessionPhase.SignedOut }
    }
    suspend fun refresh() = refreshMutex.withLock {
        val generation = sessionGeneration
        try {
            val latest = ApiClient.request("auth/me").jsonObject
            if (generation == sessionGeneration) {
                user.value = latest
                val subscription = runCatching { ApiClient.request("subscription").jsonObject }.getOrNull()
                if (generation == sessionGeneration && subscription != null) entitlements.value = subscription.objectOrNull("entitlements")
            }
        } catch (e: ApiException) {
            // Only an explicit authentication failure invalidates the local session.
            // Network failures and temporary server errors must not sign members out.
            if (generation == sessionGeneration && e.status?.let(ApiErrorPolicy::revokesSession) == true) invalidateSession()
            throw e
        }
    }
    private suspend fun reportPlatformVisit() {
        runCatching { ApiClient.request("platform-visit", HttpMethod.Post, obj("platform" to "android")) }
    }
    fun login(email: String, password: String) = runTask {
        ApiClient.request("auth/login", HttpMethod.Post, obj("email" to email, "password" to password)); refresh(); phase.value = SessionPhase.SignedIn; refreshUnread(); runCatching { PushNotifications.register() }
    }
    fun register(email: String, password: String, name: String, birthDate: String, consent: Boolean) = runTask {
        ApiClient.request("auth/register", HttpMethod.Post, obj("email" to email, "password" to password, "displayName" to name, "dateOfBirth" to birthDate, "consent" to consent)); refresh(); phase.value = SessionPhase.SignedIn; reportPlatformVisit(); runCatching { PushNotifications.register() }
    }
    fun logout() = viewModelScope.launch {
        za.co.aftrhrs.calls.NativeCalls.logout()
        stopEntitlementMonitoring()
        Presence.disconnect()
        sessionGeneration++
        user.value = null
        entitlements.value = null
        unread.intValue = 0
        phase.value = SessionPhase.SignedOut
        runCatching { PushNotifications.unregister() }
        runCatching { ApiClient.request("auth/logout", HttpMethod.Post) }
        Network.clearSessionCookie()
    }
    fun routePush(conversationId:String?,groupId:String?){
        when { !conversationId.isNullOrBlank() -> pendingConversation.value=conversationId; !groupId.isNullOrBlank() -> pendingGroup.value=groupId }
    }
    suspend fun refreshUnread() {
        runCatching {
            val direct = viewModelScope.async { ApiClient.request("conversations").jsonArray }
            val groups = viewModelScope.async { ApiClient.request("group-chats").jsonArray }
            unread.intValue = (direct.await() + groups.await()).sumOf { it.jsonObject.int("unreadCount") }
        }
    }
    fun runTask(block: suspend () -> Unit) = viewModelScope.launch { runCatching { block() }.onFailure { error.value = it.message ?: "Something went wrong" } }
}
