package za.co.aftrhrs.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.Period
import java.util.concurrent.atomic.AtomicBoolean

object ReportContract {
    val ordinaryReasons = listOf(
        "Fake Profile",
        "Inappropriate content",
        "Violence",
        "Scam or commercial",
        "Identity-based hate",
    )
    const val legacyUnderageReason = "Underage"
    val childSafetyReasons = listOf(
        legacyUnderageReason,
        "Suspected underage member",
        "Child sexual abuse or exploitation (CSAE)",
        "Child sexual abuse material (CSAM)",
        "Grooming or sexual solicitation of a minor",
    )

    fun contentLabel(contentType: String?): String = when (contentType) {
        "PROFILE_PHOTO" -> "profile photo"
        "CHAT_MESSAGE" -> "chat message or its media"
        "STATUS" -> "status"
        "GALLERY_PHOTO" -> "Vault photo"
        else -> "member profile"
    }

    fun isChildSafety(reason: String): Boolean = reason in childSafetyReasons

    fun request(
        userId: String,
        reason: String,
        details: String,
        conversationId: String? = null,
        groupId: String? = null,
        contentType: String? = null,
        contentId: String? = null,
    ): JsonObject {
        require(userId.isNotBlank()) { "A reported member is required." }
        require(reason in ordinaryReasons + childSafetyReasons) { "Select a supported reporting reason." }
        require(conversationId.isNullOrBlank() || groupId.isNullOrBlank()) {
            "A report can include conversation or group context, not both."
        }
        require(details.length <= 1000) { "Report details must be 1,000 characters or fewer." }
        return buildJsonObject {
            put("userId", userId)
            put("reason", reason)
            details.trim().takeIf { it.isNotEmpty() }?.let { put("details", it) }
            conversationId?.takeIf { it.isNotBlank() }?.let { put("conversationId", it) }
            groupId?.takeIf { it.isNotBlank() }?.let { put("groupId", it) }
            contentType?.takeIf { it.isNotBlank() }?.let { put("contentType", it) }
            contentId?.takeIf { it.isNotBlank() }?.let { put("contentId", it) }
        }
    }
}

object ApiErrorPolicy {
    /** Only authentication failures revoke the local session; feature and entitlement 403s do not. */
    fun revokesSession(statusCode: Int): Boolean = statusCode == 401
}

object RegistrationPolicy {
    fun isAdultBirthDate(value: String, today: LocalDate = LocalDate.now()): Boolean = runCatching {
        val birthDate = LocalDate.parse(value)
        !birthDate.isAfter(today) && Period.between(birthDate, today).years >= 18
    }.getOrDefault(false)
}

class SingleSubmissionGuard {
    private val inFlight = AtomicBoolean(false)
    fun tryBegin(): Boolean = inFlight.compareAndSet(false, true)
    fun finish() { inFlight.set(false) }
}
