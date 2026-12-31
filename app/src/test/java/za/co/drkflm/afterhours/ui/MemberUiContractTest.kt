package za.co.aftrhrs.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.*

class MemberUiContractTest {
    @Test fun emptyRequestsAreHiddenButRealChatsRemain() {
        fun parsed(value: String) = Json.parseToJsonElement(value).jsonObject
        assertFalse(visibleDirectConversation(parsed("""{"status":"REQUESTED","lastMessage":null}""")))
        assertTrue(visibleDirectConversation(parsed("""{"status":"REQUESTED","lastMessage":{"body":"Hi"}}""")))
        assertTrue(visibleDirectConversation(parsed("""{"status":"ACTIVE","lastMessage":null}""")))
    }
    @Test fun missingProfilePhotoIsNotARequest() {
        listOf(null, "", "null", "undefined", "Media not found", "/media", "//example.com").forEach { assertNull(profilePhotoPath(it)) }
        assertEquals("/media/abc", profilePhotoPath("/media/abc"))
    }
}
