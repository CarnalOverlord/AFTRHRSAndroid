package za.co.aftrhrs.calls

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import kotlinx.serialization.json.*

class CallContractTest {
    private val id = "57baa016-c82e-4df2-abda-9a7e510fc3d0"
    @Test fun incomingPayloadMustBeValidAndUnexpired() {
        val data = mapOf("type" to "INCOMING_CALL", "callId" to id, "mode" to "video", "expiresAt" to "2000")
        assertEquals(CallMode.Video, CallInvite.parse(data)?.mode)
        assertTrue(CallInvite.parse(data)!!.expired(2000))
        assertFalse(CallInvite.parse(data)!!.expired(1999))
        assertNull(CallInvite.parse(data + ("callId" to "not-a-uuid")))
        assertNull(CallInvite.parse(data + ("mode" to "unknown")))
    }
    @Test fun onlyRelayCandidatesAreForwarded() {
        assertNull(relayCandidate("candidate:1 1 udp 50 10.0.0.1 1234 typ host"))
        assertEquals("candidate:1 1 udp 50 203.0.113.2 1234 typ relay raddr 0.0.0.0 rport 0",
            relayCandidate("candidate:1 1 udp 50 203.0.113.2 1234 typ relay raddr 10.0.0.1 rport 5678"))
    }
    @Test fun relayCredentialsRequired() {
        val config = JSONObject("""{"iceTransportPolicy":"relay","iceServers":[{"urls":["turns:turn.example.com:5349"],"username":"temporary","credential":"secret"}]}""")
        assertEquals(1, relayServers(config)?.size)
        assertNull(relayServers(config.put("iceTransportPolicy", "all")))
    }
    @Test fun sdpDoesNotLeakLocalAddressOrCandidates() {
        val safe = privateSdp("v=0\r\no=- 1 2 IN IP4 192.168.1.2\r\nc=IN IP4 192.168.1.2\r\na=candidate:1 1 udp 50 10.0.0.1 1234 typ host\r\n")
        assertFalse(safe.contains("192.168")); assertFalse(safe.contains("candidate:")); assertTrue(safe.contains("0.0.0.0"))
    }
    @Test fun privateCallEligibility() {
        assertTrue(mayShowCall("ACTIVE", false, id, true, null))
        assertFalse(mayShowCall("REQUESTED", false, id, true, true))
        assertFalse(mayShowCall("ACTIVE", false, id, false, true))
        assertFalse(mayShowCall("ACTIVE", false, id, true, false))
        assertFalse(mayShowCall("ACTIVE", true, id, true, true))
    }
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
