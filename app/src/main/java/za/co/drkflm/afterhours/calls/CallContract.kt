package za.co.aftrhrs.calls

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import za.co.aftrhrs.data.*
import org.json.JSONObject
import java.util.UUID

enum class CallMode(val wire: String, val title: String) { Voice("voice", "Voice call"), Video("video", "Video call");
    companion object { fun parse(value: String?) = entries.firstOrNull { it.wire == value } }
}
enum class CallStage { Incoming, Ringing, Connecting, Connected }
data class CallInvite(val id: String, val mode: CallMode, val expiresAt: Long) {
    fun expired(now: Long = System.currentTimeMillis()) = expiresAt <= now
    companion object {
        fun parse(data: Map<String, String>): CallInvite? {
            if (data["type"] != "INCOMING_CALL") return null
            val id = validCallId(data["callId"]) ?: return null
            val mode = CallMode.parse(data["mode"]) ?: return null
            val expiry = data["expiresAt"]?.toLongOrNull() ?: return null
            return CallInvite(id, mode, expiry)
        }
    }
}
internal fun validCallId(raw: String?): String? = raw?.let {
    runCatching { UUID.fromString(it).toString() }.getOrNull()?.takeIf { normalized -> normalized.equals(it, true) }
}
data class CallSummary(val id: String, val conversationId: String, val callerId: String, val recipientId: String, val mode: CallMode, val expiresAt: Long) {
    fun invite() = CallInvite(id, mode, expiresAt)
    companion object {
        fun parse(value: JSONObject?): CallSummary? {
            value ?: return null
            return CallSummary(validCallId(value.optString("id")) ?: return null,
                validCallId(value.optString("conversationId")) ?: return null,
                validCallId(value.optString("callerId")) ?: return null,
                validCallId(value.optString("recipientId")) ?: return null,
                CallMode.parse(value.optString("mode")) ?: return null,
                value.optLong("expiresAt", 0)).takeIf { it.expiresAt > System.currentTimeMillis() }
        }
    }
}
data class CallUi(val invite: CallInvite, val stage: CallStage, val incoming: Boolean, val muted: Boolean = false, val speaker: Boolean = false)
internal data class RelayServer(val urls: List<String>, val username: String, val credential: String)
internal fun relayServers(payload: JSONObject): List<RelayServer>? {
    if (payload.optString("iceTransportPolicy") != "relay") return null
    val values = payload.optJSONArray("iceServers") ?: return null
    if (values.length() == 0) return null
    return (0 until values.length()).map { i ->
        val server = values.optJSONObject(i) ?: return null
        val raw = server.optJSONArray("urls") ?: return null
        val urls = (0 until raw.length()).map { raw.optString(it) }
        val username = server.optString("username")
        val credential = server.optString("credential")
        if (urls.isEmpty() || urls.any { !it.startsWith("turn:") && !it.startsWith("turns:") } || username.isBlank() || credential.isBlank()) return null
        RelayServer(urls, username, credential)
    }
}
internal fun relayCandidate(raw: String): String? {
    val parts = raw.split(Regex("\\s+")).toMutableList()
    if (parts.size < 8 || !parts[0].startsWith("candidate:") || parts[6] != "typ" || parts[7] != "relay") return null
    for (i in 0 until parts.lastIndex) {
        if (parts[i] == "raddr") parts[i+1] = "0.0.0.0"
        if (parts[i] == "rport") parts[i+1] = "0"
    }
    return parts.joinToString(" ")
}
internal fun privateSdp(raw: String): String = raw.lineSequence().filter {
    it.isNotBlank() && !it.startsWith("a=candidate:") && !it.startsWith("a=end-of-candidates")
}.map { line ->
    val p = line.split(' ').toMutableList()
    when {
        line.startsWith("o=") && p.size == 6 -> p[5] = if (p[4] == "IP6") "::" else "0.0.0.0"
        line.startsWith("c=") && p.size == 3 -> p[2] = if (p[1] == "IP6") "::" else "0.0.0.0"
        line.startsWith("a=rtcp:") && p.size == 4 -> p[3] = if (p[2] == "IP6") "::" else "0.0.0.0"
    }
    p.joinToString(" ")
}.joinToString("\r\n", postfix = "\r\n")

fun mayShowCall(status: String, announcement: Boolean, partner: String?, premium: Boolean, allowMessages: Boolean?): Boolean =
    status == "ACTIVE" && !announcement && !partner.isNullOrBlank() && premium && allowMessages != false

fun visibleDirectConversation(conversation: JsonObject): Boolean = conversation.str("status") != "REQUESTED" ||
    conversation.bool("systemAnnouncement") || (conversation["lastMessage"] != null && conversation["lastMessage"] != JsonNull) || conversation.int("unreadCount") > 0

/** Reject sentinel strings and malformed paths before any profile photo request. */
fun profilePhotoPath(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (value.lowercase() in setOf("null", "undefined", "nil", "none", "n/a", "media not found", "/media", "not found")) return null
    return value.takeIf { it.startsWith("/") && !it.startsWith("//") || it.startsWith("https://") || it.startsWith("uploads/") || it.startsWith("default-avatars/") }
}
