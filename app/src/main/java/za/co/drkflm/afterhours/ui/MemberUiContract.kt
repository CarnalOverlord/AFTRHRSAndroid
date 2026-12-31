package za.co.aftrhrs.ui

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import za.co.aftrhrs.data.bool
import za.co.aftrhrs.data.int
import za.co.aftrhrs.data.str

fun visibleDirectConversation(conversation: JsonObject): Boolean = conversation.str("status") != "REQUESTED" ||
    conversation.bool("systemAnnouncement") || (conversation["lastMessage"] != null && conversation["lastMessage"] != JsonNull) || conversation.int("unreadCount") > 0

/** Reject sentinel strings and malformed paths before any profile photo request. */
fun profilePhotoPath(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (value.lowercase() in setOf("null", "undefined", "nil", "none", "n/a", "media not found", "/media", "not found")) return null
    return value.takeIf { it.startsWith("/") && !it.startsWith("//") || it.startsWith("https://") || it.startsWith("uploads/") || it.startsWith("default-avatars/") }
}
