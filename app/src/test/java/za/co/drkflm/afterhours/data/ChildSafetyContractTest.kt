package za.co.aftrhrs.data

import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ChildSafetyContractTest {
    @Test fun `report categories retain existing values and match backend values`() {
        assertEquals(
            listOf("Fake Profile", "Inappropriate content", "Violence", "Scam or commercial", "Identity-based hate"),
            ReportContract.ordinaryReasons,
        )
        assertEquals("Underage", ReportContract.childSafetyReasons.first())
        assertEquals(
            listOf(
                "Underage",
                "Suspected underage member",
                "Child sexual abuse or exploitation (CSAE)",
                "Child sexual abuse material (CSAM)",
                "Grooming or sexual solicitation of a minor",
            ),
            ReportContract.childSafetyReasons,
        )
        assertTrue(ReportContract.isChildSafety("Underage"))
        assertFalse(ReportContract.isChildSafety("Fake Profile"))
    }

    @Test fun `report serialization targets the selected member and adds conversation context`() {
        val payload = ReportContract.request(
            userId = "reported-member-id",
            reason = "Child sexual abuse material (CSAM)",
            details = "  Synthetic factual report  ",
            conversationId = "conversation-id",
        )
        assertEquals("reported-member-id", payload.getValue("userId").jsonPrimitive.content)
        assertEquals("Child sexual abuse material (CSAM)", payload.getValue("reason").jsonPrimitive.content)
        assertEquals("Synthetic factual report", payload.getValue("details").jsonPrimitive.content)
        assertEquals("conversation-id", payload.getValue("conversationId").jsonPrimitive.content)
        assertFalse("groupId" in payload)
        assertFalse("messageId" in payload)
        assertFalse("mediaId" in payload)
    }

    @Test fun `group reports include group context and omit blank optional details`() {
        val payload = ReportContract.request(
            userId = "selected-sender-id",
            reason = "Suspected underage member",
            details = "  ",
            groupId = "group-id",
        )
        assertEquals("selected-sender-id", payload.getValue("userId").jsonPrimitive.content)
        assertEquals("group-id", payload.getValue("groupId").jsonPrimitive.content)
        assertNull(payload["details"])
        assertNull(payload["conversationId"])
    }

    @Test fun `report serializer rejects unsupported values and ambiguous context`() {
        assertThrows(IllegalArgumentException::class.java) {
            ReportContract.request("member", "Invented category", "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReportContract.request("member", "Underage", "", "conversation", "group")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReportContract.request("member", "Underage", "x".repeat(1001))
        }
    }

    @Test fun `registration keeps server consent and rejects underage invalid and future birth dates`() {
        val today = LocalDate.of(2026, 12, 2)
        assertTrue(RegistrationPolicy.isAdultBirthDate("2008-12-02", today))
        assertFalse(RegistrationPolicy.isAdultBirthDate("2008-12-03", today))
        assertFalse(RegistrationPolicy.isAdultBirthDate("2027-01-01", today))
        assertFalse(RegistrationPolicy.isAdultBirthDate("not-a-date", today))
    }

    @Test fun `only authentication failures revoke sessions`() {
        assertTrue(ApiErrorPolicy.revokesSession(401))
        assertFalse(ApiErrorPolicy.revokesSession(403))
        assertFalse(ApiErrorPolicy.revokesSession(404))
        assertFalse(ApiErrorPolicy.revokesSession(409))
    }

    @Test fun `report submission guard blocks duplicates and permits retry after failure`() {
        val guard = SingleSubmissionGuard()
        assertTrue(guard.tryBegin())
        assertFalse(guard.tryBegin())
        guard.finish()
        assertTrue(guard.tryBegin())
    }
}
