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
import java.io.IOException
import java.util.Locale

enum class SessionPhase { Loading, SignedOut, SignedIn }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    var phase = androidx.compose.runtime.mutableStateOf(SessionPhase.Loading); private set
    var user = androidx.compose.runtime.mutableStateOf<JsonObject?>(null); private set
    var entitlements = androidx.compose.runtime.mutableStateOf<JsonObject?>(null); private set
    var error = androidx.compose.runtime.mutableStateOf<String?>(null)
    var authBusy = androidx.compose.runtime.mutableStateOf(false); private set
    var unread = androidx.compose.runtime.mutableIntStateOf(0); private set
    var pendingConversation = androidx.compose.runtime.mutableStateOf<String?>(null)
    var pendingGroup = androidx.compose.runtime.mutableStateOf<String?>(null)
    var appleAuthorizationUrl = androidx.compose.runtime.mutableStateOf<String?>(null)
    var appleNeedsProfileSetup = androidx.compose.runtime.mutableStateOf(false)
    var appleProfileEmail = androidx.compose.runtime.mutableStateOf("")
    var appleProfileName = androidx.compose.runtime.mutableStateOf("")
    var googleAuthorizationUrl = androidx.compose.runtime.mutableStateOf<String?>(null)
    var googleNeedsProfileSetup = androidx.compose.runtime.mutableStateOf(false)
    var googleProfileEmail = androidx.compose.runtime.mutableStateOf("")
    var googleProfileName = androidx.compose.runtime.mutableStateOf("")

    val canEnter: Boolean get() {
        // Liveness and age assurance are not access gates in this app flow.
        // Authentication/session validity remains enforced by the backend.
        return user.value != null
    }

    private val refreshMutex = Mutex()
    private var sessionGeneration = 0L
    private var entitlementMonitor: Job? = null
    private var entitlementSocket: Socket? = null
    fun startEntitlementMonitoring() {
        if (entitlementMonitor != null) return
        entitlementMonitor = viewModelScope.launch {
            if (phase.value == SessionPhase.SignedIn) runCatching { refresh() }.discard()
            while (true) {
                delay(30_000)
                if (phase.value == SessionPhase.SignedIn) runCatching { refresh() }.discard()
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
                        viewModelScope.launch { if (phase.value == SessionPhase.SignedIn) runCatching { refresh() }.discard() }
                    }
                    socket.on(Socket.EVENT_CONNECT) {
                        viewModelScope.launch { if (phase.value == SessionPhase.SignedIn) runCatching { refresh() }.discard() }
                    }
                    socket.connect()
                }
            }.discard()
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
    }

    init {
        ApiClient.onAuthenticationExpired = {
            viewModelScope.launch(Dispatchers.Main.immediate) { invalidateSession() }
        }
        restore()
    }

    private fun authFailureMessage(error: Throwable): String {
        if (error is ApiException) return when (error.status) {
            429 -> "Too many sign-in attempts. Please wait a moment, then try again."
            in 500..599 -> "AFTRHRS is temporarily unavailable. Please try again shortly."
            else -> error.message ?: "Sign-in failed. Please check your details and try again."
        }
        val networkFailure = generateSequence(error as Throwable?) { it.cause }.any {
            it is IOException || it.javaClass.simpleName.contains("Timeout", ignoreCase = true)
        }
        return if (networkFailure) {
            "We couldn't connect to AFTRHRS. Check your internet connection and try again."
        } else {
            error.message ?: "Sign-in failed. Please try again."
        }
    }

    private fun runAuthTask(block: suspend () -> Unit) = viewModelScope.launch {
        if (authBusy.value) return@launch
        authBusy.value = true
        error.value = null
        try {
            block()
        } catch (e: Exception) {
            error.value = authFailureMessage(e)
        } finally {
            authBusy.value = false
        }
    }

    private fun invalidateSession() {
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
        if (!Network.hasSessionCookie()) {
            phase.value = SessionPhase.SignedOut
            return@launch
        }
        runCatching { refresh() }.onSuccess {
            phase.value = SessionPhase.SignedIn
            viewModelScope.launch { reportPlatformVisit(); refreshUnread(); runCatching { PushNotifications.register() }.discard() }
        }.onFailure {
            phase.value = SessionPhase.SignedOut
            if (Network.hasSessionCookie()) error.value = authFailureMessage(it)
        }.discard()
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
        runCatching { ApiClient.request("platform-visit", HttpMethod.Post, obj("platform" to "android")) }.discard()
    }
    fun login(email: String, password: String) = runAuthTask {
        ApiClient.request("auth/login", HttpMethod.Post, obj("email" to email.trim().lowercase(Locale.ROOT), "password" to password))
        refresh()
        phase.value = SessionPhase.SignedIn
        viewModelScope.launch { refreshUnread(); runCatching { PushNotifications.register() }.discard() }
    }
    fun register(email: String, password: String, name: String, birthDate: String, consent: Boolean) = runAuthTask {
        ApiClient.request("auth/register", HttpMethod.Post, obj("email" to email.trim().lowercase(Locale.ROOT), "password" to password, "displayName" to name.trim(), "dateOfBirth" to birthDate, "consent" to consent))
        refresh()
        phase.value = SessionPhase.SignedIn
        viewModelScope.launch { reportPlatformVisit(); runCatching { PushNotifications.register() }.discard() }
    }
    fun startAppleSignIn() = runAuthTask {
        val state = java.util.UUID.randomUUID().toString().replace("-", "") + java.util.UUID.randomUUID().toString().replace("-", "")
        val nonce = java.util.UUID.randomUUID().toString().replace("-", "") + java.util.UUID.randomUUID().toString().replace("-", "")
        val response = ApiClient.request("auth/apple/start", HttpMethod.Post, obj("platform" to "android", "state" to state, "nonce" to nonce)).jsonObject
        val authorizationUrl = response.strOrNull("authorizationUrl") ?: error("Apple sign-in is not configured for Android yet.")
        getApplication<Application>().getSharedPreferences("apple_sign_in", 0).edit().putString("state", state).apply()
        appleAuthorizationUrl.value = authorizationUrl
    }
    fun completeAppleWebSignIn(state: String) = runAuthTask {
        val preferences = getApplication<Application>().getSharedPreferences("apple_sign_in", 0)
        if (preferences.getString("state", null) != state) error("Apple sign-in state did not match. Please try again.")
        val response = ApiClient.request("auth/apple/complete", HttpMethod.Post, obj("state" to state)).jsonObject
        if (response["needsProfileSetup"]?.jsonPrimitive?.booleanOrNull == true) {
            appleNeedsProfileSetup.value = true
            appleProfileEmail.value = response.strOrNull("email") ?: ""
            appleProfileName.value = response.strOrNull("displayName") ?: ""
            return@runAuthTask
        }
        preferences.edit().remove("state").apply()
        finishAppleSignIn()
    }
    fun startGoogleSignIn() = runAuthTask {
        val state = java.util.UUID.randomUUID().toString().replace("-", "") + java.util.UUID.randomUUID().toString().replace("-", "")
        val nonce = java.util.UUID.randomUUID().toString().replace("-", "") + java.util.UUID.randomUUID().toString().replace("-", "")
        val verifier = java.util.UUID.randomUUID().toString().replace("-", "") + java.util.UUID.randomUUID().toString().replace("-", "")
        val response = ApiClient.request("auth/google/start", HttpMethod.Post, obj(
            "platform" to "android", "state" to state, "nonce" to nonce, "codeVerifier" to verifier,
        )).jsonObject
        val authorizationUrl = response.strOrNull("authorizationUrl") ?: error("Google sign-in is not configured yet.")
        getApplication<Application>().getSharedPreferences("google_sign_in", 0).edit().putString("state", state).apply()
        googleAuthorizationUrl.value = authorizationUrl
    }
    fun completeGoogleSignIn(state: String) = runAuthTask {
        val preferences = getApplication<Application>().getSharedPreferences("google_sign_in", 0)
        if (preferences.getString("state", null) != state) error("Google sign-in state did not match. Please try again.")
        val response = ApiClient.request("auth/google/complete", HttpMethod.Post, obj("state" to state)).jsonObject
        if (response["needsProfileSetup"]?.jsonPrimitive?.booleanOrNull == true) {
            googleNeedsProfileSetup.value = true
            googleProfileEmail.value = response.strOrNull("email") ?: ""
            googleProfileName.value = response.strOrNull("displayName") ?: ""
            return@runAuthTask
        }
        preferences.edit().remove("state").apply()
        finishGoogleSignIn()
    }
    fun completeGoogleProfile(name: String, birthDate: String, consent: Boolean) = runAuthTask {
        val preferences = getApplication<Application>().getSharedPreferences("google_sign_in", 0)
        val state = preferences.getString("state", null) ?: error("Google sign-in expired. Please try again.")
        ApiClient.request("auth/google/complete", HttpMethod.Post, obj(
            "state" to state, "displayName" to name.trim(), "dateOfBirth" to birthDate, "consent" to consent,
        ))
        preferences.edit().remove("state").apply()
        googleNeedsProfileSetup.value = false
        finishGoogleSignIn()
    }
    fun cancelGoogleSignIn() {
        getApplication<Application>().getSharedPreferences("google_sign_in", 0).edit().remove("state").apply()
        googleNeedsProfileSetup.value = false
        googleAuthorizationUrl.value = null
    }
    private suspend fun finishGoogleSignIn() {
        refresh()
        phase.value = SessionPhase.SignedIn
        viewModelScope.launch { reportPlatformVisit(); refreshUnread(); runCatching { PushNotifications.register() }.discard() }
    }
    fun completeAppleProfile(name: String, birthDate: String, consent: Boolean) = runAuthTask {
        val preferences = getApplication<Application>().getSharedPreferences("apple_sign_in", 0)
        val state = preferences.getString("state", null) ?: error("Apple sign-in expired. Please try again.")
        ApiClient.request("auth/apple/complete", HttpMethod.Post, obj(
            "state" to state,
            "displayName" to name.trim(),
            "dateOfBirth" to birthDate,
            "consent" to consent,
        ))
        preferences.edit().remove("state").apply()
        appleNeedsProfileSetup.value = false
        finishAppleSignIn()
    }
    fun cancelAppleSignIn() {
        getApplication<Application>().getSharedPreferences("apple_sign_in", 0).edit().remove("state").apply()
        appleNeedsProfileSetup.value = false
        appleAuthorizationUrl.value = null
    }
    private suspend fun finishAppleSignIn() {
        refresh()
        phase.value = SessionPhase.SignedIn
        viewModelScope.launch { reportPlatformVisit(); refreshUnread(); runCatching { PushNotifications.register() }.discard() }
    }
    fun logout() = viewModelScope.launch {
        stopEntitlementMonitoring()
        Presence.disconnect()
        sessionGeneration++
        user.value = null
        entitlements.value = null
        unread.intValue = 0
        phase.value = SessionPhase.SignedOut
        runCatching { PushNotifications.unregister() }.discard()
        runCatching { ApiClient.request("auth/logout", HttpMethod.Post) }.discard()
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
        }.discard()
    }
    fun runTask(block: suspend () -> Unit) = viewModelScope.launch { runCatching { block() }.onFailure { error.value = it.message ?: "Something went wrong" }.discard() }
}
